package jam

import (
	"errors"
	"net/netip"
	"strings"
	"testing"
)

func TestJoinCodeRoundTrip(t *testing.T) {
	invitation := Invitation{
		Address: netip.MustParseAddrPort("192.168.43.1:41233"),
		Secret:  "a1b2c3d4",
	}

	code, err := invitation.Code()
	if err != nil {
		t.Fatalf("Code: %v", err)
	}
	if len(code) != 19 || strings.Count(code, "-") != 3 {
		t.Fatalf("code = %q, want four groups of four", code)
	}
	parsed, err := ParseCode(code)
	if err != nil {
		t.Fatalf("ParseCode: %v", err)
	}
	if parsed != invitation {
		t.Fatalf("parsed = %+v, want %+v", parsed, invitation)
	}
}

func TestParseCodeAcceptsTypedAndScannedText(t *testing.T) {
	invitation := Invitation{Address: netip.MustParseAddrPort("10.0.0.7:5000"), Secret: "00ff10ee"}
	code, _ := invitation.Code()
	qrText, err := invitation.QRText()
	if err != nil {
		t.Fatalf("QRText: %v", err)
	}
	lookalikes := strings.NewReplacer("0", "O", "1", "l").Replace(strings.ToLower(code))

	for _, text := range []string{code, qrText, strings.ToLower(code), strings.ReplaceAll(code, "-", " "), lookalikes, "  " + code + "\n"} {
		parsed, err := ParseCode(text)
		if err != nil || parsed != invitation {
			t.Fatalf("ParseCode(%q) = %+v, %v", text, parsed, err)
		}
	}
}

func TestParseCodeRejectsOtherText(t *testing.T) {
	for _, text := range []string{"", "hello", "K7QD-9MZA", "UUUU-UUUU-UUUU-UUUU", "0000-0000-0000-0000"} {
		if _, err := ParseCode(text); !errors.Is(err, ErrInvalidCode) {
			t.Fatalf("ParseCode(%q) error = %v, want ErrInvalidCode", text, err)
		}
	}
}

func TestCodeNeedsAnIPv4Address(t *testing.T) {
	invitation := Invitation{Address: netip.MustParseAddrPort("[fe80::1]:5000"), Secret: "00000000"}
	if _, err := invitation.Code(); err == nil {
		t.Fatalf("an IPv6 address got a code")
	}
}
