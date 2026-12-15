package jam

import (
	"encoding/base32"
	"encoding/binary"
	"encoding/hex"
	"errors"
	"fmt"
	"net/netip"
	"strings"
)

// A join code holds the host's IPv4 address (4 bytes), its port (2 bytes) and
// the session secret (4 bytes) as 16 base32 symbols, written in four groups
// ("K7QD-9MZA-X2PT-4RHW"). The QR code carries the same text behind a prefix.
const (
	codeAlphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
	codeBytes    = 10
	secretBytes  = 4
	// QRPrefix starts the text of a join QR code.
	QRPrefix = "drift-jam://"
)

// ErrInvalidCode is returned for text that is not a join code.
var ErrInvalidCode = errors.New("that is not a jam code")

var codeEncoding = base32.NewEncoding(codeAlphabet).WithPadding(base32.NoPadding)

// Invitation is what a join code says: where the host listens and the secret
// that lets the holder in without asking.
type Invitation struct {
	Address netip.AddrPort
	// Secret is lowercase hex.
	Secret string
}

// Endpoint is "address:port".
func (invitation Invitation) Endpoint() string {
	return invitation.Address.String()
}

// Code writes the invitation as a join code.
func (invitation Invitation) Code() (string, error) {
	address := invitation.Address.Addr()
	if !address.Is4() {
		return "", fmt.Errorf("jam: join codes hold IPv4 addresses only, got %s", address)
	}
	secret, err := hex.DecodeString(invitation.Secret)
	if err != nil || len(secret) != secretBytes {
		return "", fmt.Errorf("jam: secret %q is not %d bytes of hex", invitation.Secret, secretBytes)
	}
	raw := make([]byte, 0, codeBytes)
	addressBytes := address.As4()
	raw = append(raw, addressBytes[:]...)
	raw = binary.BigEndian.AppendUint16(raw, invitation.Address.Port())
	raw = append(raw, secret...)
	return groupCode(codeEncoding.EncodeToString(raw)), nil
}

// QRText is the text a QR code shows for the invitation.
func (invitation Invitation) QRText() (string, error) {
	code, err := invitation.Code()
	if err != nil {
		return "", err
	}
	return QRPrefix + code, nil
}

func groupCode(symbols string) string {
	groups := make([]string, 0, len(symbols)/4)
	for start := 0; start < len(symbols); start += 4 {
		groups = append(groups, symbols[start:start+4])
	}
	return strings.Join(groups, "-")
}

// ParseCode reads a typed join code or the text of a scanned QR code. Case,
// spaces and dashes do not matter, and the look-alikes O, I and L count as 0 and 1.
func ParseCode(text string) (Invitation, error) {
	symbols := normalizeCode(text)
	raw, err := codeEncoding.DecodeString(symbols)
	if err != nil || len(raw) != codeBytes {
		return Invitation{}, ErrInvalidCode
	}
	address := netip.AddrFrom4([4]byte(raw[:4]))
	port := binary.BigEndian.Uint16(raw[4:6])
	if port == 0 {
		return Invitation{}, ErrInvalidCode
	}
	return Invitation{
		Address: netip.AddrPortFrom(address, port),
		Secret:  hex.EncodeToString(raw[6:]),
	}, nil
}

func normalizeCode(text string) string {
	trimmed := strings.TrimSpace(text)
	if len(trimmed) >= len(QRPrefix) && strings.EqualFold(trimmed[:len(QRPrefix)], QRPrefix) {
		trimmed = trimmed[len(QRPrefix):]
	}
	var symbols strings.Builder
	for _, symbol := range strings.ToUpper(trimmed) {
		switch symbol {
		case '-', ' ':
			continue
		case 'O':
			symbol = '0'
		case 'I', 'L':
			symbol = '1'
		}
		symbols.WriteRune(symbol)
	}
	return symbols.String()
}

// invitationFor builds the invitation of a host reachable at host:port.
func invitationFor(host string, port int, secret string) (Invitation, error) {
	address, err := netip.ParseAddr(host)
	if err != nil {
		return Invitation{}, fmt.Errorf("jam: host address %q: %w", host, err)
	}
	return Invitation{Address: netip.AddrPortFrom(address, uint16(port)), Secret: secret}, nil
}
