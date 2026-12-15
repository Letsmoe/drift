package jam

import (
	"encoding/json"
	"fmt"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/queue"
)

// protocolVersion changes when messages stop being understood by older apps.
const protocolVersion = 1

// Message types. A receiver ignores types it does not know, so the party
// speaker's clock sync and schedules (#62) could join without breaking apps
// that predate them.
const (
	// Guest to host: who is knocking, with a secret or token when it has one.
	wireHello = "hello"
	// Host to guest: the host asks its owner whether to let the guest in.
	wireWaiting = "waiting"
	// Host to guest: the guest is in; carries its member ID, token and the whole session.
	wireWelcome = "welcome"
	// Host to guest: not let in, for this session.
	wireDeclined = "declined"
	// Host to guest: could not join (wrong code, full, incompatible).
	wireRejected = "rejected"
	// Host to guests: everyone in the session.
	wireRoster = "roster"
	// Host to guests: the shared queue, with the adds it contains.
	wireQueue = "queue"
	// Host to guests: what the host's player does.
	wirePlayback = "playback"
	// Guest to host: queue this track.
	wireAdd = "add"
	// Host to guest: these adds are in the queue (sent on their own for repeats).
	wireAck = "ack"
	// Either side: the session or the connection ends on purpose.
	wireBye = "bye"

	// Guest to host: a request for the host's clock, stamped when written.
	wireClockPing = "clockPing"
	// Host to guest: the answer, with the host's clock when it read and wrote it.
	wireClockPong = "clockPong"
	// Guest to host: how well the guest follows the schedule.
	wireSyncReport = "syncReport"
	// Host to guests: the party speaker is on or off, and the newest schedule.
	wireParty = "party"
	// Host to guests: a tick test at a host time.
	wireTick = "tick"
	// Guest to host: please start a tick test.
	wireTickRequest = "tickRequest"
)

type wireMessage struct {
	Type     string `json:"type"`
	Protocol int    `json:"protocol,omitempty"`

	// hello
	Name     string `json:"name,omitempty"`
	DeviceID string `json:"deviceId,omitempty"`
	Secret   string `json:"secret,omitempty"`
	Token    string `json:"token,omitempty"`

	// welcome; Session tells a guest whether the host is the session it knew.
	MemberID string `json:"memberId,omitempty"`
	Session  string `json:"session,omitempty"`

	Members  []Member     `json:"members,omitempty"`
	Queue    *queue.State `json:"queue,omitempty"`
	Version  uint64       `json:"version,omitempty"`
	Origin   string       `json:"origin,omitempty"`
	Playback *Playback    `json:"playback,omitempty"`

	// add and ack
	RequestID string       `json:"requestId,omitempty"`
	Track     *music.Track `json:"track,omitempty"`
	Acks      []string     `json:"acks,omitempty"`

	Reason string `json:"reason,omitempty"`

	// clockPing and clockPong; times are clock readings in nanoseconds.
	Sequence          uint64 `json:"sequence,omitempty"`
	ClockSent         int64  `json:"clockSent,omitempty"`
	ClockHostReceived int64  `json:"clockHostReceived,omitempty"`
	ClockHostSent     int64  `json:"clockHostSent,omitempty"`

	// syncReport
	Sync *MemberSync `json:"sync,omitempty"`

	// welcome and party
	Party *PartyInfo `json:"party,omitempty"`
	// tick
	Tick *PartyTick `json:"tick,omitempty"`
}

func encodeWire(message wireMessage) ([]byte, error) {
	encoded, err := json.Marshal(message)
	if err != nil {
		return nil, fmt.Errorf("jam: encode message: %w", err)
	}
	return encoded, nil
}

func decodeWire(data []byte) (wireMessage, bool) {
	var message wireMessage
	if json.Unmarshal(data, &message) != nil {
		return wireMessage{}, false
	}
	return message, message.Type != ""
}

// isNewer is the Lamport order Listen Together uses for queue states: a higher
// version wins, and equal versions break by origin so everyone agrees.
func isNewer(version uint64, origin string, currentVersion uint64, currentOrigin string) bool {
	if version != currentVersion {
		return version > currentVersion
	}
	return origin > currentOrigin
}

func fingerprintOf(state queue.State) string {
	encoded, err := json.Marshal(state)
	if err != nil {
		return ""
	}
	return string(encoded)
}
