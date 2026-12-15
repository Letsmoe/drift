package jam

import (
	"context"
	"errors"
	"fmt"
	"net"
	"net/http"
	"sync"
	"time"

	"github.com/gorilla/websocket"
)

const (
	webSocketPath          = "/jam"
	defaultPingInterval    = 5 * time.Second
	webSocketWriteTimeout  = 5 * time.Second
	webSocketDialTimeout   = 5 * time.Second
	webSocketMessageLimit  = 8 << 20
	acceptedLinksBuffering = 16
)

var errListenerClosed = errors.New("jam: listener closed")

// WebSocketTransport carries a jam over WebSockets on the local network. A
// link that stays silent for two ping intervals counts as dead.
type WebSocketTransport struct {
	// ListenAddress is where the host listens; empty means every interface on a random port.
	ListenAddress string
	// PingInterval defaults to 5 seconds.
	PingInterval time.Duration
}

func (transport WebSocketTransport) pingInterval() time.Duration {
	if transport.PingInterval <= 0 {
		return defaultPingInterval
	}
	return transport.PingInterval
}

// Listen starts serving guests.
func (transport WebSocketTransport) Listen() (Listener, error) {
	address := transport.ListenAddress
	if address == "" {
		address = ":0"
	}
	var listenConfig net.ListenConfig
	tcpListener, err := listenConfig.Listen(context.Background(), "tcp", address)
	if err != nil {
		return nil, fmt.Errorf("jam: listen: %w", err)
	}
	listener := &webSocketListener{
		tcp:          tcpListener,
		pingInterval: transport.pingInterval(),
		accepted:     make(chan Link, acceptedLinksBuffering),
		done:         make(chan struct{}),
	}
	listener.mux = http.NewServeMux()
	listener.mux.HandleFunc(webSocketPath, listener.handle)
	listener.server = &http.Server{Handler: listener.mux, ReadHeaderTimeout: 5 * time.Second}
	go func() { _ = listener.server.Serve(tcpListener) }()
	return listener, nil
}

// Dial connects to a host listening at endpoint ("address:port").
func (transport WebSocketTransport) Dial(ctx context.Context, endpoint string) (Link, error) {
	dialer := websocket.Dialer{HandshakeTimeout: webSocketDialTimeout}
	connection, response, err := dialer.DialContext(ctx, "ws://"+endpoint+webSocketPath, nil)
	if response != nil && response.Body != nil {
		_ = response.Body.Close()
	}
	if err != nil {
		return nil, fmt.Errorf("jam: dial %s: %w", endpoint, err)
	}
	return newWebSocketLink(connection, transport.pingInterval()), nil
}

// Mount serves more on the port guests dial, e.g. the host's audio.
func (listener *webSocketListener) Mount(pattern string, handler http.Handler) {
	listener.mux.Handle(pattern, handler)
}

type webSocketListener struct {
	tcp          net.Listener
	mux          *http.ServeMux
	server       *http.Server
	pingInterval time.Duration
	accepted     chan Link
	done         chan struct{}
	closeOnce    sync.Once
}

var upgrader = websocket.Upgrader{
	// Guests are apps, not browsers; there is no page whose origin could be abused.
	CheckOrigin: func(*http.Request) bool { return true },
}

func (listener *webSocketListener) handle(writer http.ResponseWriter, request *http.Request) {
	connection, err := upgrader.Upgrade(writer, request, nil)
	if err != nil {
		return
	}
	link := newWebSocketLink(connection, listener.pingInterval)
	select {
	case listener.accepted <- link:
	case <-listener.done:
		_ = link.Close()
	}
}

func (listener *webSocketListener) Accept() (Link, error) {
	select {
	case link := <-listener.accepted:
		return link, nil
	case <-listener.done:
		return nil, errListenerClosed
	}
}

func (listener *webSocketListener) Port() int {
	address, ok := listener.tcp.Addr().(*net.TCPAddr)
	if !ok {
		return 0
	}
	return address.Port
}

func (listener *webSocketListener) Close() error {
	listener.closeOnce.Do(func() { close(listener.done) })
	if err := listener.server.Close(); err != nil {
		return fmt.Errorf("jam: close listener: %w", err)
	}
	return nil
}

type webSocketLink struct {
	connection *websocket.Conn
	patience   time.Duration
	writeMutex sync.Mutex
	closeOnce  sync.Once
	done       chan struct{}
}

func newWebSocketLink(connection *websocket.Conn, pingInterval time.Duration) *webSocketLink {
	link := &webSocketLink{connection: connection, patience: 2 * pingInterval, done: make(chan struct{})}
	connection.SetReadLimit(webSocketMessageLimit)
	_ = connection.SetReadDeadline(time.Now().Add(link.patience))
	connection.SetPongHandler(func(string) error {
		return connection.SetReadDeadline(time.Now().Add(link.patience))
	})
	go link.ping(pingInterval)
	return link
}

// ping keeps a quiet link alive and makes a dead one fail its reader.
func (link *webSocketLink) ping(interval time.Duration) {
	ticker := time.NewTicker(interval)
	defer ticker.Stop()
	for {
		select {
		case <-ticker.C:
			deadline := time.Now().Add(webSocketWriteTimeout)
			if link.connection.WriteControl(websocket.PingMessage, nil, deadline) != nil {
				_ = link.Close()
				return
			}
		case <-link.done:
			return
		}
	}
}

func (link *webSocketLink) Send(message []byte) error {
	link.writeMutex.Lock()
	defer link.writeMutex.Unlock()
	_ = link.connection.SetWriteDeadline(time.Now().Add(webSocketWriteTimeout))
	if err := link.connection.WriteMessage(websocket.TextMessage, message); err != nil {
		return fmt.Errorf("jam: send: %w", err)
	}
	return nil
}

func (link *webSocketLink) Receive() ([]byte, error) {
	_, message, err := link.connection.ReadMessage()
	if err != nil {
		return nil, fmt.Errorf("jam: receive: %w", err)
	}
	// Any traffic proves the other side is there.
	_ = link.connection.SetReadDeadline(time.Now().Add(link.patience))
	return message, nil
}

func (link *webSocketLink) Close() error {
	var err error
	link.closeOnce.Do(func() {
		close(link.done)
		err = link.connection.Close()
	})
	if err != nil {
		return fmt.Errorf("jam: close link: %w", err)
	}
	return nil
}
