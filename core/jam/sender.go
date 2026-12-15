package jam

import "sync"

// outboxSize is how many messages may wait for a slow link before it is
// given up on.
const outboxSize = 256

// sender writes to one link in order, from its own goroutine, so that a slow
// phone never blocks the session lock or the other guests.
type sender struct {
	link   Link
	outbox chan []byte

	mutex  sync.Mutex
	closed bool
}

func newSender(link Link) *sender {
	outgoing := &sender{link: link, outbox: make(chan []byte, outboxSize)}
	go outgoing.run()
	return outgoing
}

func (outgoing *sender) run() {
	for data := range outgoing.outbox {
		if outgoing.link.Send(data) != nil {
			_ = outgoing.link.Close()
			outgoing.discardRest()
			return
		}
	}
	_ = outgoing.link.Close()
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
	outgoing.mutex.Lock()
	defer outgoing.mutex.Unlock()
	if outgoing.closed {
		return
	}
	select {
	case outgoing.outbox <- data:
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
