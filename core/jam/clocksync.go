package jam

import (
	"context"
	"time"
)

// Clock sync runs over the jam link. A guest sends a burst of pings, each
// stamped with its own clock when it is written; the host answers every one
// with its clock at reading and at writing; the guest stamps the answer when
// it is read. ClockSample turns the four stamps into an offset, and the
// estimator keeps the best of each burst.

const (
	clockBurstSize = 10
	// clockBurstGap spaces the pings of a burst so they do not queue behind each other.
	clockBurstGap = 20 * time.Millisecond
	// clockPongTimeout is how long a ping waits for its answer before the burst moves on.
	clockPongTimeout = time.Second
	// clockWarmupBursts are the first bursts, which follow each other quickly so a new guest is in sync within seconds.
	clockWarmupBursts   = 4
	clockWarmupInterval = 500 * time.Millisecond
	// clockInterval is the time between bursts while the party speaker is on.
	clockInterval = 4 * time.Second
	// clockIdleInterval keeps the estimate warm while it is off, so turning it on needs no wait.
	clockIdleInterval = 30 * time.Second
	// syncReportInterval is how often a guest tells the host how well it follows.
	syncReportInterval = 2 * time.Second
)

// pongArrival is a clockPong with the local time it was read.
type pongArrival struct {
	message    wireMessage
	receivedAt time.Duration
}

// receivePong hands an answer to the burst waiting for it.
func (guest *guestSession) receivePong(message wireMessage, receivedAt time.Duration) {
	select {
	case guest.pongs <- pongArrival{message: message, receivedAt: receivedAt}:
	default:
	}
}

// startClockSync starts the burst and report loops of the connection that was just welcomed.
func (guest *guestSession) startClockSync() {
	guest.mutex.Lock()
	connection := guest.connection
	outgoing := guest.outgoing
	guest.mutex.Unlock()
	if connection == nil || outgoing == nil {
		return
	}
	go guest.clockLoop(connection, outgoing)
	go guest.reportLoop(connection, outgoing)
}

func (guest *guestSession) clockLoop(connection context.Context, outgoing *sender) {
	for burstIndex := 0; connection.Err() == nil; burstIndex++ {
		samples := guest.runBurst(connection, outgoing)
		guest.estimator.AddBurst(samples)
		guest.sendSyncReport(outgoing)
		guest.jam.notify()
		guest.waitForNextBurst(connection, burstIndex)
	}
}

func (guest *guestSession) waitForNextBurst(connection context.Context, burstIndex int) {
	interval := clockIdleInterval
	enabled, _ := guest.jam.party.snapshot()
	if enabled {
		interval = clockInterval
	}
	if burstIndex < clockWarmupBursts {
		interval = clockWarmupInterval
	}
	timer := time.NewTimer(interval)
	defer timer.Stop()
	select {
	case <-timer.C:
	case <-guest.clockWake:
	case <-connection.Done():
	}
}

// runBurst sends the pings of one burst, one at a time, and collects the answers.
func (guest *guestSession) runBurst(connection context.Context, outgoing *sender) []ClockSample {
	samples := make([]ClockSample, 0, clockBurstSize)
	for range clockBurstSize {
		if connection.Err() != nil {
			return samples
		}
		sample, ok := guest.pingOnce(connection, outgoing)
		if ok {
			samples = append(samples, sample)
		}
		sleepContext(connection, clockBurstGap)
	}
	return samples
}

func (guest *guestSession) pingOnce(connection context.Context, outgoing *sender) (ClockSample, bool) {
	sequence := guest.pingCount.Add(1)
	outgoing.sendStamped(func(now time.Duration) wireMessage {
		return wireMessage{Type: wireClockPing, Sequence: sequence, ClockSent: int64(now)}
	})
	timeout := time.NewTimer(clockPongTimeout)
	defer timeout.Stop()
	for {
		select {
		case arrival := <-guest.pongs:
			if arrival.message.Sequence != sequence {
				continue
			}
			return sampleOf(arrival), true
		case <-timeout.C:
			return ClockSample{}, false
		case <-connection.Done():
			return ClockSample{}, false
		}
	}
}

func sampleOf(arrival pongArrival) ClockSample {
	return ClockSample{
		Sent:         time.Duration(arrival.message.ClockSent),
		HostReceived: time.Duration(arrival.message.ClockHostReceived),
		HostSent:     time.Duration(arrival.message.ClockHostSent),
		Received:     arrival.receivedAt,
	}
}

func sleepContext(connection context.Context, wait time.Duration) {
	timer := time.NewTimer(wait)
	defer timer.Stop()
	select {
	case <-timer.C:
	case <-connection.Done():
	}
}

func (guest *guestSession) reportLoop(connection context.Context, outgoing *sender) {
	ticker := time.NewTicker(syncReportInterval)
	defer ticker.Stop()
	for {
		select {
		case <-ticker.C:
			guest.sendSyncReport(outgoing)
		case <-connection.Done():
			return
		}
	}
}

// syncReport is this guest's figures as the host and the other phones see them.
func (guest *guestSession) syncReport() MemberSync {
	now := guest.jam.config.clock()
	synced := guest.estimator.Synced()
	uncertainty := guest.estimator.Uncertainty(now)
	errorMillis := guest.jam.party.syncError()
	return MemberSync{
		Synced:            synced,
		OffsetMillis:      durationMillis(guest.estimator.Offset(now)),
		UncertaintyMillis: durationMillis(uncertainty),
		ErrorMillis:       errorMillis,
		Quality:           qualityOf(uncertainty, errorMillis, synced),
	}
}

func (guest *guestSession) sendSyncReport(outgoing *sender) {
	report := guest.syncReport()
	outgoing.send(wireMessage{Type: wireSyncReport, Sync: &report})
}

func (guest *guestSession) clockStatus() ClockStatus {
	now := guest.jam.config.clock()
	return ClockStatus{
		Synced:            guest.estimator.Synced(),
		OffsetMillis:      durationMillis(guest.estimator.Offset(now)),
		UncertaintyMillis: durationMillis(guest.estimator.Uncertainty(now)),
		SkewPartsPerMil:   guest.estimator.Skew(),
		Bursts:            guest.estimator.Bursts(),
	}
}

func durationMillis(value time.Duration) float64 {
	return float64(value) / float64(time.Millisecond)
}

// answerPing replies to a guest's ping with the host's clock at reading and at writing.
func (host *hostSession) answerPing(outgoing *sender, ping wireMessage, receivedAt time.Duration) {
	outgoing.sendStamped(func(now time.Duration) wireMessage {
		return wireMessage{
			Type:              wireClockPong,
			Sequence:          ping.Sequence,
			ClockSent:         ping.ClockSent,
			ClockHostReceived: int64(receivedAt),
			ClockHostSent:     int64(now),
		}
	})
}
