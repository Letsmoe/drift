package jam

import (
	"sync"
	"time"
)

// outboxSize is how many messages may wait for a slow link before it is
// given up on.
const outboxSize = 256

// outboxItem is a message that is already encoded, or one that is built the
// moment it is written so it can carry the clock of that moment.
type outboxItem struct {
	data  []byte
	stamp func(now time.Duration) wireMessage
}

// sender writes to one link in order, from its own goroutine, so that a slow
// phone never blocks the session lock or the other guests.
type sender struct {
	link   Link
	clock  Clock
	outbox chan outboxItem

	mutex  sync.Mutex
	closed bool
}

func newSender(link Link, clock Clock) *sender {
	outgoing := &sender{link: link, clock: clock, outbox: make(chan outboxItem, outboxSize)}
	go outgoing.run()
	return outgoing
}

func (outgoing *sender) run() {
	for item := range outgoing.outbox {
		if outgoing.write(item) != nil {
			_ = outgoing.link.Close()
			outgoing.discardRest()
			return
		}
	}
	_ = outgoing.link.Close()
}

func (outgoing *sender) write(item outboxItem) error {
	data := item.data
	if item.stamp != nil {
		encoded, err := encodeWire(item.stamp(outgoing.clock()))
		if err != nil {
			return nil
		}
		data = encoded
	}
	return outgoing.link.Send(data)
}

// discardRest keeps receiving so finish can close the outbox.
func (outgoing *sender) discardRest() {
	for range outgoing.outbox {
		continue
	}
}

// send queues a message without blocking. A link whose outbox is full is
// closed; the guest then reconnects and gets the whole state again.
func (outgoing *sender) send(message wireMessage) {
	data, err := encodeWire(message)
	if err != nil {
		return
	}
	outgoing.enqueue(outboxItem{data: data})
}

// sendStamped queues a message that is built when it is written, with the
// clock reading of that moment, so clock sync does not count the time the
// message waited in the outbox.
func (outgoing *sender) sendStamped(build func(now time.Duration) wireMessage) {
	outgoing.enqueue(outboxItem{stamp: build})
}

func (outgoing *sender) enqueue(item outboxItem) {
	outgoing.mutex.Lock()
	defer outgoing.mutex.Unlock()
	if outgoing.closed {
		return
	}
	select {
	case outgoing.outbox <- item:
	default:
		_ = outgoing.link.Close()
	}
}

// finish closes the link once everything queued before has been written.
func (outgoing *sender) finish() {
	outgoing.mutex.Lock()
	defer outgoing.mutex.Unlock()
	if outgoing.closed {
		return
	}
	outgoing.closed = true
	close(outgoing.outbox)
}
