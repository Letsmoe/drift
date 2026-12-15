package jam

import (
	"crypto/subtle"
	"net/http"
)

// audioMounter is a listener that can serve more than the jam link on its
// port. The WebSocket listener can; a transport that cannot just has no host
// audio, and guests then resolve every song themselves.
type audioMounter interface {
	Mount(pattern string, handler http.Handler)
}

// serveAudio lets guests fetch a song from the host, for the phones that are
// offline or would resolve another file than the host plays.
func (host *hostSession) serveAudio() {
	handler := host.jam.config.audioHandler
	mounter, ok := host.listener.(audioMounter)
	if handler == nil || !ok {
		return
	}
	mounter.Mount("GET /stream/{videoId}", host.audioGate(handler))
}

// audioGate only serves guests the host let in: they hold a token from their welcome.
func (host *hostSession) audioGate(next http.Handler) http.Handler {
	return http.HandlerFunc(func(writer http.ResponseWriter, request *http.Request) {
		token := request.URL.Query().Get("token")
		if token == "" || !host.hasToken(token) {
			http.Error(writer, "not in this jam", http.StatusForbidden)
			return
		}
		next.ServeHTTP(writer, request)
	})
}

func (host *hostSession) hasToken(token string) bool {
	host.mutex.Lock()
	defer host.mutex.Unlock()
	for _, guest := range host.members {
		if subtle.ConstantTimeCompare([]byte(guest.token), []byte(token)) == 1 {
			return true
		}
	}
	return false
}
