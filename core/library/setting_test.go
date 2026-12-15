package library

import "testing"

func TestSettingRoundTrip(t *testing.T) {
	library, _ := openTestLibrary(t)
	ctx := t.Context()

	_, found, err := library.Setting(ctx, "example")
	if err != nil || found {
		t.Fatalf("unset setting = found %v, error %v, want not found", found, err)
	}

	for _, value := range []string{"first", "second"} {
		err = library.SetSetting(ctx, "example", value)
		if err != nil {
			t.Fatal(err)
		}
		stored, found, err := library.Setting(ctx, "example")
		if err != nil || !found || stored != value {
			t.Fatalf("setting = %q (found %v, error %v), want %q", stored, found, err, value)
		}
	}
}
