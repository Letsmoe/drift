package mobile

import "testing"

func TestRecommendationTimeZoneAcceptsNamesAndRejectsUnknownOnes(t *testing.T) {
	core, _ := openTestCore(t)
	for _, timeZone := range []string{"Europe/Berlin", "UTC", ""} {
		err := core.SetRecommendationTimeZone(timeZone)
		if err != nil {
			t.Errorf("SetRecommendationTimeZone(%q) = %v, want no error", timeZone, err)
		}
	}
	err := core.SetRecommendationTimeZone("Mars/Olympus")
	if err == nil {
		t.Error("an unknown time zone must be an error")
	}
}
