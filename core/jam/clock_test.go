package jam

import (
	"math"
	"math/rand"
	"testing"
	"time"
)

// simulatedLink is a guest and a host with their own clocks over a network
// with different delays in each direction. True time is the simulation's own
// time axis; the guest clock equals it, the host clock runs fast by skew and
// starts at base.
type simulatedLink struct {
	random *rand.Rand
	base   time.Duration
	skew   float64

	uplink, downlink   time.Duration
	uplinkJitter       time.Duration
	downlinkJitter     time.Duration
	spikeProbability   float64
	spike              time.Duration
	hostProcessingTime time.Duration
}

func (link *simulatedLink) hostClock(trueTime time.Duration) time.Duration {
	return link.base + time.Duration(float64(trueTime)*(1+link.skew))
}

func (link *simulatedLink) delay(minimum, jitter time.Duration) time.Duration {
	delay := minimum + time.Duration(link.random.ExpFloat64()*float64(jitter))
	if link.random.Float64() < link.spikeProbability {
		delay += time.Duration(link.random.Float64() * float64(link.spike))
	}
	return delay
}

// exchange runs one request at true time start and returns the sample and the
// true time the reply arrived.
func (link *simulatedLink) exchange(start time.Duration) (ClockSample, time.Duration) {
	arrival := start + link.delay(link.uplink, link.uplinkJitter)
	reply := arrival + link.hostProcessingTime
	back := reply + link.delay(link.downlink, link.downlinkJitter)
	return ClockSample{
		Sent:         start,
		HostReceived: link.hostClock(arrival),
		HostSent:     link.hostClock(reply),
		Received:     back,
	}, back
}

// burst runs count exchanges spaced apart and returns the samples and the end time.
func (link *simulatedLink) burst(start time.Duration, count int, spacing time.Duration) ([]ClockSample, time.Duration) {
	samples := make([]ClockSample, 0, count)
	now := start
	for range count {
		sample, back := link.exchange(now)
		samples = append(samples, sample)
		now = back + spacing
	}
	return samples, now
}

func (link *simulatedLink) trueOffset(trueTime time.Duration) time.Duration {
	return link.hostClock(trueTime) - trueTime
}

type accuracy struct {
	maxError time.Duration
	rms      time.Duration
}

// run feeds bursts to an estimator for the given duration and measures the
// estimate against the truth once every burst has finished (after warmUp bursts).
func (link *simulatedLink) run(duration time.Duration, warmUp int) accuracy {
	estimator := NewClockEstimator()
	now := time.Duration(0)
	var sumSquares float64
	var counted int
	var worst time.Duration
	for burstIndex := 0; now < duration; burstIndex++ {
		samples, end := link.burst(now, 10, 20*time.Millisecond)
		estimator.AddBurst(samples)
		if burstIndex >= warmUp {
			// Judge the estimate on the way: at the end of the burst and 2 s later, as a scheduler would use it.
			for _, probe := range []time.Duration{end, end + 2*time.Second} {
				difference := estimator.Offset(probe) - link.trueOffset(probe)
				if absoluteDuration(difference) > worst {
					worst = absoluteDuration(difference)
				}
				sumSquares += math.Pow(float64(difference), 2)
				counted++
			}
		}
		interval := 4 * time.Second
		if burstIndex < 4 {
			interval = 500 * time.Millisecond
		}
		now = end + interval
	}
	return accuracy{maxError: worst, rms: time.Duration(math.Sqrt(sumSquares / float64(counted)))}
}

func absoluteDuration(value time.Duration) time.Duration {
	if value < 0 {
		return -value
	}
	return value
}

func TestSampleOffsetAndRoundTrip(t *testing.T) {
	// Host clock is 1000 s ahead; 5 ms each way, 1 ms of host processing.
	sample := ClockSample{
		Sent:         10 * time.Second,
		HostReceived: 1010*time.Second + 5*time.Millisecond,
		HostSent:     1010*time.Second + 6*time.Millisecond,
		Received:     10*time.Second + 11*time.Millisecond,
	}
	if got := sample.RoundTrip(); got != 10*time.Millisecond {
		t.Fatalf("round trip = %v, want 10ms", got)
	}
	if got := sample.Offset(); got != 1000*time.Second {
		t.Fatalf("offset = %v, want 1000s", got)
	}
}

func TestEstimatorTracksAsymmetricJitteryDriftingClock(t *testing.T) {
	// Wi-Fi like: 2 ms up, 3 ms down (0.5 ms of unavoidable asymmetry error),
	// exponential jitter, spikes of up to 80 ms, and a host clock 45 ppm fast.
	link := &simulatedLink{
		random: rand.New(rand.NewSource(1)),
		base:   123456*time.Second + 789*time.Millisecond,
		skew:   45e-6,
		uplink: 2 * time.Millisecond, downlink: 3 * time.Millisecond,
		uplinkJitter: 1500 * time.Microsecond, downlinkJitter: 2500 * time.Microsecond,
		spikeProbability: 0.1, spike: 80 * time.Millisecond,
		hostProcessingTime: 150 * time.Microsecond,
	}
	result := link.run(10*time.Minute, 3)
	t.Logf("asymmetric jittery link: max error %v, rms %v", result.maxError, result.rms)
	if result.maxError > 2*time.Millisecond {
		t.Fatalf("max error %v, want within 2ms", result.maxError)
	}
	if result.rms > 1*time.Millisecond {
		t.Fatalf("rms error %v, want within 1ms", result.rms)
	}
}

func TestEstimatorWithHeavilyAsymmetricLinkStaysWithinTheAsymmetryBound(t *testing.T) {
	// 2 ms up and 10 ms down: no exchange can see this, so the error is the
	// half difference (4 ms) and must not be much worse.
	link := &simulatedLink{
		random: rand.New(rand.NewSource(2)),
		base:   -50 * time.Second,
		skew:   -30e-6,
		uplink: 2 * time.Millisecond, downlink: 10 * time.Millisecond,
		uplinkJitter: 2 * time.Millisecond, downlinkJitter: 3 * time.Millisecond,
		spikeProbability: 0.15, spike: 120 * time.Millisecond,
		hostProcessingTime: 200 * time.Microsecond,
	}
	result := link.run(10*time.Minute, 3)
	t.Logf("heavily asymmetric link: max error %v, rms %v", result.maxError, result.rms)
	if result.maxError > 5*time.Millisecond {
		t.Fatalf("max error %v, want within 5ms (4ms of that is the asymmetry)", result.maxError)
	}
}

func TestEstimatorOnQuietLoopbackIsAccurateToTensOfMicroseconds(t *testing.T) {
	link := &simulatedLink{
		random: rand.New(rand.NewSource(3)),
		base:   7 * time.Hour,
		skew:   80e-6,
		uplink: 200 * time.Microsecond, downlink: 200 * time.Microsecond,
		uplinkJitter: 50 * time.Microsecond, downlinkJitter: 50 * time.Microsecond,
		hostProcessingTime: 50 * time.Microsecond,
	}
	result := link.run(5*time.Minute, 3)
	t.Logf("quiet link: max error %v, rms %v", result.maxError, result.rms)
	if result.maxError > 300*time.Microsecond {
		t.Fatalf("max error %v, want within 300us", result.maxError)
	}
}

func TestEstimatorLearnsTheSkewAndKeepsTheEstimateBetweenBursts(t *testing.T) {
	link := &simulatedLink{
		random: rand.New(rand.NewSource(4)),
		base:   3 * time.Second,
		skew:   60e-6,
		uplink: 2 * time.Millisecond, downlink: 2 * time.Millisecond,
		uplinkJitter: time.Millisecond, downlinkJitter: time.Millisecond,
		hostProcessingTime: 100 * time.Microsecond,
	}
	estimator := NewClockEstimator()
	now := time.Duration(0)
	for range 60 {
		samples, end := link.burst(now, 10, 20*time.Millisecond)
		estimator.AddBurst(samples)
		now = end + 4*time.Second
	}
	if skew := estimator.Skew(); math.Abs(skew-60) > 15 {
		t.Fatalf("skew = %.1f ppm, want about 60", skew)
	}
	// 20 s after the last burst the prediction must still be good: that is what the skew is for.
	probe := now + 16*time.Second
	difference := absoluteDuration(estimator.Offset(probe) - link.trueOffset(probe))
	if difference > 2*time.Millisecond {
		t.Fatalf("error 20s after the last burst = %v, want within 2ms", difference)
	}
}

func TestEstimatorFollowsAClockThatSteps(t *testing.T) {
	link := &simulatedLink{
		random: rand.New(rand.NewSource(5)),
		uplink: 2 * time.Millisecond, downlink: 2 * time.Millisecond,
		uplinkJitter: time.Millisecond, downlinkJitter: time.Millisecond,
		hostProcessingTime: 100 * time.Microsecond,
	}
	estimator := NewClockEstimator()
	now := time.Duration(0)
	for range 20 {
		samples, end := link.burst(now, 10, 20*time.Millisecond)
		estimator.AddBurst(samples)
		now = end + 2*time.Second
	}
	link.base = 800 * time.Millisecond
	for range 8 {
		samples, end := link.burst(now, 10, 20*time.Millisecond)
		estimator.AddBurst(samples)
		now = end + 2*time.Second
	}
	difference := absoluteDuration(estimator.Offset(now) - link.trueOffset(now))
	if difference > 2*time.Millisecond {
		t.Fatalf("error after a clock step = %v, want within 2ms", difference)
	}
}

func TestEstimatorInversesAgree(t *testing.T) {
	estimator := NewClockEstimator()
	link := &simulatedLink{
		random: rand.New(rand.NewSource(6)),
		base:   9999 * time.Second,
		skew:   50e-6,
		uplink: time.Millisecond, downlink: time.Millisecond,
		hostProcessingTime: 100 * time.Microsecond,
	}
	now := time.Duration(0)
	for range 10 {
		samples, end := link.burst(now, 8, 10*time.Millisecond)
		estimator.AddBurst(samples)
		now = end + time.Second
	}
	local := now + 3*time.Second
	roundTrip := estimator.LocalTime(estimator.HostTime(local))
	if absoluteDuration(roundTrip-local) > time.Microsecond {
		t.Fatalf("LocalTime(HostTime(x)) = %v, want %v", roundTrip, local)
	}
}

func TestEstimatorIgnoresBurstsWithoutUsableSamples(t *testing.T) {
	estimator := NewClockEstimator()
	if estimator.AddBurst(nil) {
		t.Fatal("an empty burst was used")
	}
	// A reply that claims the host took longer than the whole exchange is nonsense.
	nonsense := ClockSample{Sent: 0, HostReceived: 0, HostSent: time.Second, Received: time.Millisecond}
	if estimator.AddBurst([]ClockSample{nonsense}) {
		t.Fatal("a negative round trip was used")
	}
	if estimator.Synced() {
		t.Fatal("estimator synced without a measurement")
	}
}
