package innertube

import "testing"

func TestHeatMap(t *testing.T) {
	server := newFakeServer(t)
	server.respondWithFixture(t, "next", "testdata/next_heatmap.json")

	markers, err := server.client().HeatMap(t.Context(), "UM6Cts99XdA")
	if err != nil {
		t.Fatal(err)
	}

	request := server.lastRequest(t, "next")
	if request.contextClient()["clientName"] != Web.Name {
		t.Errorf("clientName = %v, want %s", request.contextClient()["clientName"], Web.Name)
	}
	if len(markers) != 100 {
		t.Fatalf("markers = %d, want 100", len(markers))
	}
	first := markers[0]
	if first.StartMillis != 0 || first.DurationMillis != 1630 || first.Intensity < 0.85 || first.Intensity > 0.86 {
		t.Errorf("first marker = %+v", first)
	}
	peak := markers[34]
	if peak.StartMillis != 55420 || peak.Intensity != 1 {
		t.Errorf("peak marker = %+v, want the slice at 55420 ms with intensity 1", peak)
	}
}

func TestHeatMapIsEmptyWithoutMarkers(t *testing.T) {
	server := newFakeServer(t)
	server.responses["next"] = []byte(`{"frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"payload":{"likeStatusEntity":{"likeStatus":"LIKE"}}}]}}}`)

	markers, err := server.client().HeatMap(t.Context(), "UM6Cts99XdA")
	if err != nil {
		t.Fatal(err)
	}
	if len(markers) != 0 {
		t.Errorf("markers = %+v, want none", markers)
	}
}
