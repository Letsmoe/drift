package jam

import "context"

// Link is one message-oriented connection between a guest and the host. A
// message is delivered whole and in order; Receive fails for good once the
// connection is dead, so the session layer needs no keep-alive of its own.
type Link interface {
	Send(message []byte) error
	// Receive blocks until the next message arrives.
	Receive() ([]byte, error)
	Close() error
}

// Listener hands out the links of guests that connect to the host.
type Listener interface {
	// Accept blocks until a guest connects; it fails once the listener is closed.
	Accept() (Link, error)
	// Port is the TCP port guests dial, put into join codes and announcements.
	Port() int
	Close() error
}

// Transport is how guests and the host reach each other. The WebSocket
// transport over the local network is the one built today; Bluetooth and
// Wi-Fi Direct (for rooms without a shared network) are platform work that
// plugs in here, and would also need their own join code format.
type Transport interface {
	Listen() (Listener, error)
	// Dial connects to a host at the endpoint a join code or a nearby jam gave,
	// as "address:port".
	Dial(ctx context.Context, endpoint string) (Link, error)
}
