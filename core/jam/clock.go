package jam

import (
	"math"
	"slices"
	"sync"
	"time"
)

// Clock is a monotonic clock: it only moves forward, at a steady rate, and
// does not jump when the user or the network sets the wall clock. Durations
// since any fixed origin will do; the jam only ever uses differences.
type Clock func() time.Duration

var processStart = time.Now()

// MonotonicClock reads the process's monotonic clock (CLOCK_MONOTONIC on
// Linux and Android, so it stops while the device sleeps, like System.nanoTime).
func MonotonicClock() time.Duration {
	return time.Since(processStart)
}

// ClockSample is one request and reply between a guest and the host. Each
// stamp is taken as close to the wire as possible: when the message is written
// or when the read returns, not when it has been parsed.
type ClockSample struct {
	// Sent is the guest's clock when the request was written.
	Sent time.Duration
	// HostReceived is the host's clock when the request was read.
	HostReceived time.Duration
	// HostSent is the host's clock when the reply was written.
	HostSent time.Duration
	// Received is the guest's clock when the reply was read.
	Received time.Duration
}

// RoundTrip is the time the messages spent on the network, without the host's
// processing time.
func (sample ClockSample) RoundTrip() time.Duration {
	return (sample.Received - sample.Sent) - (sample.HostSent - sample.HostReceived)
}

// Offset is the host clock minus the guest clock, assuming both directions
// took equally long. The true error is at most half the round trip, and equal
// to half the difference between the two directions' delays.
func (sample ClockSample) Offset() time.Duration {
	return ((sample.HostReceived - sample.Sent) + (sample.HostSent - sample.Received)) / 2
}

// middle is the guest time the offset belongs to.
func (sample ClockSample) middle() time.Duration {
	return (sample.Sent + sample.Received) / 2
}

// Tuning of the estimator. The measurement noise follows the round trip of the
// best samples; the process noise lets the offset wander a little and the
// skew, the difference in clock speed between two phones, change slowly.
const (
	// usedSamples are the lowest-round-trip samples of a burst that count.
	usedSamples = 3
	// roundTripSlack keeps samples whose round trip is within this factor of the best.
	roundTripSlack = 2.0
	// measurementFloor is the noise left when the round trip is tiny (loopback).
	measurementFloor = 50 * time.Microsecond
	// initialSkewSigma bounds the speed difference of two phone clocks (crystals are good for about 50 ppm).
	initialSkewSigma = 100e-6
	// offsetWalk is how fast the offset may wander in seconds per square root of a second.
	offsetWalk = 2e-6
	// skewWalk is how fast the skew may change in 1 per square root of a second.
	skewWalk = 5e-9
	// outlierSigmas is how far a burst may be from the prediction before it is suspected.
	outlierSigmas = 5.0
	// outlierMargin keeps a very confident filter from rejecting honest jumps of a millisecond.
	outlierMargin = 2 * time.Millisecond
	// outliersBeforeReset is how many suspicious bursts in a row mean the clock really stepped.
	outliersBeforeReset = 3
)

// ClockEstimator tracks the host's clock as a function of the local clock:
// host = local + offset + skew * (local - reference). Each burst of NTP-style
// exchanges gives one measurement (the offset of the lowest-round-trip
// samples, with a noise that follows their round trip); a Kalman filter over
// the offset and the skew combines them, so the estimate keeps following the
// two clocks as they run apart instead of jumping with every burst.
// It is safe for concurrent use.
type ClockEstimator struct {
	mutex sync.Mutex

	synced    bool
	reference time.Duration
	// offset is host minus local at the reference, in seconds.
	offset float64
	// skew is the host clock's speed minus the local one's, as a fraction.
	skew float64
	// covariance of (offset, skew): offsetVariance, cross, skewVariance.
	offsetVariance float64
	cross          float64
	skewVariance   float64

	bursts   int
	outliers int
}

// NewClockEstimator returns an estimator that is not synced until the first burst.
func NewClockEstimator() *ClockEstimator {
	return &ClockEstimator{}
}

// Synced reports whether at least one burst was measured.
func (estimator *ClockEstimator) Synced() bool {
	estimator.mutex.Lock()
	defer estimator.mutex.Unlock()
	return estimator.synced
}

// Bursts is how many bursts the estimate rests on.
func (estimator *ClockEstimator) Bursts() int {
	estimator.mutex.Lock()
	defer estimator.mutex.Unlock()
	return estimator.bursts
}

// AddBurst combines a burst of samples into the estimate and reports whether
// it was used (a burst with no usable sample, or one rejected as an outlier,
// leaves the estimate alone).
func (estimator *ClockEstimator) AddBurst(samples []ClockSample) bool {
	measurement, ok := measureBurst(samples)
	if !ok {
		return false
	}
	estimator.mutex.Lock()
	defer estimator.mutex.Unlock()
	if !estimator.synced {
		estimator.reset(measurement)
		return true
	}
	return estimator.update(measurement)
}

// measurement is what one burst says about the offset.
type measurement struct {
	at       time.Duration
	offset   float64
	variance float64
}

func measureBurst(samples []ClockSample) (measurement, bool) {
	usable := make([]ClockSample, 0, len(samples))
	for _, sample := range samples {
		if sample.RoundTrip() >= 0 {
			usable = append(usable, sample)
		}
	}
	if len(usable) == 0 {
		return measurement{}, false
	}
	slices.SortFunc(usable, func(first, second ClockSample) int {
		return int(first.RoundTrip() - second.RoundTrip())
	})
	best := usable[0].RoundTrip()
	limit := time.Duration(float64(best)*roundTripSlack) + measurementFloor
	var chosen []ClockSample
	for _, sample := range usable {
		if len(chosen) == usedSamples || sample.RoundTrip() > limit {
			break
		}
		chosen = append(chosen, sample)
	}
	return combine(chosen), true
}

// combine averages the offsets of the chosen samples (relative to the first, so
// the arithmetic stays small) and derives the noise from the best round trip
// and from how much the samples disagree.
func combine(chosen []ClockSample) measurement {
	anchor := chosen[0]
	var offsetSum, timeSum float64
	for _, sample := range chosen {
		offsetSum += (sample.Offset() - anchor.Offset()).Seconds()
		timeSum += (sample.middle() - anchor.middle()).Seconds()
	}
	count := float64(len(chosen))
	meanOffset := anchor.Offset().Seconds() + offsetSum/count
	var spread float64
	for _, sample := range chosen {
		difference := sample.Offset().Seconds() - meanOffset
		spread += difference * difference
	}
	spread /= count
	// A quarter of the round trip is a realistic one-sigma bound of the asymmetry error.
	sigma := math.Max(anchor.RoundTrip().Seconds()/4, measurementFloor.Seconds())
	return measurement{
		at:       anchor.middle() + time.Duration(timeSum/count*float64(time.Second)),
		offset:   meanOffset,
		variance: sigma*sigma + spread,
	}
}

func (estimator *ClockEstimator) reset(burst measurement) {
	estimator.synced = true
	estimator.reference = burst.at
	estimator.offset = burst.offset
	estimator.skew = 0
	estimator.offsetVariance = burst.variance
	estimator.cross = 0
	estimator.skewVariance = initialSkewSigma * initialSkewSigma
	estimator.bursts = 1
	estimator.outliers = 0
}

// predictTo moves the state to a later guest time.
func (estimator *ClockEstimator) predictTo(at time.Duration) {
	elapsed := (at - estimator.reference).Seconds()
	if elapsed <= 0 {
		return
	}
	estimator.offset += estimator.skew * elapsed
	offsetVariance := estimator.offsetVariance + 2*elapsed*estimator.cross +
		elapsed*elapsed*estimator.skewVariance + offsetWalk*offsetWalk*elapsed
	cross := estimator.cross + elapsed*estimator.skewVariance
	estimator.offsetVariance = offsetVariance
	estimator.cross = cross
	estimator.skewVariance += skewWalk * skewWalk * elapsed
	estimator.reference = at
}

func (estimator *ClockEstimator) update(burst measurement) bool {
	if burst.at < estimator.reference {
		// A burst measured before the last one arrived late; the newer one is worth more.
		return false
	}
	estimator.predictTo(burst.at)
	innovation := burst.offset - estimator.offset
	innovationVariance := estimator.offsetVariance + burst.variance
	limit := outlierSigmas*math.Sqrt(innovationVariance) + outlierMargin.Seconds()
	if estimator.bursts >= 3 && math.Abs(innovation) > limit {
		estimator.outliers++
		if estimator.outliers >= outliersBeforeReset {
			estimator.reset(burst)
			return true
		}
		return false
	}
	estimator.outliers = 0
	offsetGain := estimator.offsetVariance / innovationVariance
	skewGain := estimator.cross / innovationVariance
	estimator.offset += offsetGain * innovation
	estimator.skew += skewGain * innovation
	estimator.skewVariance -= skewGain * estimator.cross
	estimator.cross -= offsetGain * estimator.cross
	estimator.offsetVariance -= offsetGain * estimator.offsetVariance
	estimator.bursts++
	return true
}

// offsetAt is the estimated host minus local clock at a guest time.
func (estimator *ClockEstimator) offsetAt(local time.Duration) time.Duration {
	elapsed := (local - estimator.reference).Seconds()
	return time.Duration((estimator.offset + estimator.skew*elapsed) * float64(time.Second))
}

// HostTime is the host's clock when the local clock reads local.
func (estimator *ClockEstimator) HostTime(local time.Duration) time.Duration {
	estimator.mutex.Lock()
	defer estimator.mutex.Unlock()
	return local + estimator.offsetAt(local)
}

// LocalTime is the local clock when the host's clock reads host: the inverse of
// HostTime, which the scheduler needs to start a song at a host time.
func (estimator *ClockEstimator) LocalTime(host time.Duration) time.Duration {
	estimator.mutex.Lock()
	defer estimator.mutex.Unlock()
	// host = local + offset + skew * (local - reference), solved for local.
	referenceHost := estimator.reference + time.Duration(estimator.offset*float64(time.Second))
	return estimator.reference + time.Duration(float64(host-referenceHost)/(1+estimator.skew))
}

// Offset is the estimated host minus local clock at a guest time.
func (estimator *ClockEstimator) Offset(local time.Duration) time.Duration {
	estimator.mutex.Lock()
	defer estimator.mutex.Unlock()
	return estimator.offsetAt(local)
}

// Skew is how much faster the host's clock runs than the local one, in parts per million.
func (estimator *ClockEstimator) Skew() float64 {
	estimator.mutex.Lock()
	defer estimator.mutex.Unlock()
	return estimator.skew * 1e6
}

// Uncertainty is the estimate's one-sigma error at a guest time, which grows
// the longer the last burst is ago.
func (estimator *ClockEstimator) Uncertainty(local time.Duration) time.Duration {
	estimator.mutex.Lock()
	defer estimator.mutex.Unlock()
	if !estimator.synced {
		return time.Hour
	}
	elapsed := math.Max((local - estimator.reference).Seconds(), 0)
	variance := estimator.offsetVariance + 2*elapsed*estimator.cross +
		elapsed*elapsed*estimator.skewVariance + offsetWalk*offsetWalk*elapsed
	return time.Duration(math.Sqrt(variance) * float64(time.Second))
}

// Forget drops the estimate, e.g. when the host is another one.
func (estimator *ClockEstimator) Forget() {
	estimator.mutex.Lock()
	defer estimator.mutex.Unlock()
	estimator.synced = false
	estimator.reference = 0
	estimator.offset = 0
	estimator.skew = 0
	estimator.offsetVariance = 0
	estimator.cross = 0
	estimator.skewVariance = 0
	estimator.bursts = 0
	estimator.outliers = 0
}
