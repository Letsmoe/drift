package music

import "testing"

func TestIsLocalCover(t *testing.T) {
	cases := map[string]bool{
		"http://127.0.0.1:43399/cover/WBCSqBJu4F0": true,
		"http://localhost:8080/cover/abc":          true,
		"http://[::1]:8080/cover/abc":              true,
		"http://127.0.0.1:43399/stream/abc":        false,
		"https://i.ytimg.com/vi/abc/hqdefault.jpg": false,
		"https://lh3.googleusercontent.com/cover/": false,
		"": false,
	}
	for rawURL, want := range cases {
		if got := IsLocalCover(rawURL); got != want {
			t.Errorf("IsLocalCover(%q) = %v, want %v", rawURL, got, want)
		}
	}
}

func TestWithoutLocalCoverKeepsRemoteThumbnails(t *testing.T) {
	track := Track{VideoID: "abc", Thumbnails: []Thumbnail{
		{URL: "http://127.0.0.1:1/cover/abc"},
		{URL: "https://img/abc", Width: 226, Height: 226},
	}}

	cleaned := track.WithoutLocalCover()

	if len(cleaned.Thumbnails) != 1 || cleaned.Thumbnails[0].URL != "https://img/abc" {
		t.Fatalf("thumbnails = %v", cleaned.Thumbnails)
	}
}

func TestWithoutLocalCoverFallsBackToTheVideoStill(t *testing.T) {
	track := Track{VideoID: "abc", Thumbnails: []Thumbnail{{URL: "http://127.0.0.1:1/cover/abc"}}}

	cleaned := track.WithoutLocalCover()

	if len(cleaned.Thumbnails) != 1 || cleaned.Thumbnails[0].URL != "https://i.ytimg.com/vi/abc/hqdefault.jpg" {
		t.Fatalf("thumbnails = %v", cleaned.Thumbnails)
	}
}
