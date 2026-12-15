package mobile

import "github.com/letsmoe/drift/core/library"

// SmartPlaylists lists the smart playlists as library.SmartPlaylistSummary JSON. Each
// carries `"smart": true`, its rules, the number of tracks it selects now and a cover.
func (core *Core) SmartPlaylists() (string, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return "", err
	}
	summaries, err := lib.SmartPlaylists(core.ctx)
	return encodeResult(summaries, err)
}

// SmartPlaylist returns a smart playlist with the tracks its rules select now as
// library.SmartPlaylistPage JSON. Its tracks cannot be edited, only its rules.
func (core *Core) SmartPlaylist(id string) (string, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return "", err
	}
	page, err := lib.SmartPlaylistPage(core.ctx, id)
	return encodeResult(page, err)
}

// CreateSmartPlaylist makes a smart playlist from library.SmartRules JSON and returns
// it as library.SmartPlaylist JSON. Missing rule fields get their defaults.
func (core *Core) CreateSmartPlaylist(name string, rulesJSON string) (string, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return "", err
	}
	var rules library.SmartRules
	err = decode(rulesJSON, &rules)
	if err != nil {
		return "", err
	}
	playlist, err := lib.CreateSmartPlaylist(core.ctx, name, rules)
	return encodeResult(playlist, err)
}

// UpdateSmartPlaylist replaces the name and the rules (library.SmartRules JSON) of a smart playlist.
func (core *Core) UpdateSmartPlaylist(id string, name string, rulesJSON string) error {
	lib, err := core.requireLibrary()
	if err != nil {
		return err
	}
	var rules library.SmartRules
	err = decode(rulesJSON, &rules)
	if err != nil {
		return err
	}
	return lib.UpdateSmartPlaylist(core.ctx, id, name, rules)
}

// DeleteSmartPlaylist removes a smart playlist; downloads that only it needed go with it.
func (core *Core) DeleteSmartPlaylist(id string) error {
	lib, err := core.requireLibrary()
	if err != nil {
		return err
	}
	return lib.DeleteSmartPlaylist(core.ctx, id)
}

// EvaluateSmartRules returns the tracks (music.Track JSON array) the rules select, without storing anything.
func (core *Core) EvaluateSmartRules(rulesJSON string) (string, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return "", err
	}
	var rules library.SmartRules
	err = decode(rulesJSON, &rules)
	if err != nil {
		return "", err
	}
	tracks, err := lib.EvaluateSmartRules(core.ctx, rules)
	return encodeResult(tracks, err)
}

// CountSmartRules returns how many tracks the rules select, at most their limit; the
// rule editor shows it while the user edits.
func (core *Core) CountSmartRules(rulesJSON string) (int, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return 0, err
	}
	var rules library.SmartRules
	err = decode(rulesJSON, &rules)
	if err != nil {
		return 0, err
	}
	return lib.CountSmartRules(core.ctx, rules)
}

// SmartPlaylistPresets returns the built-in presets as library.SmartPreset JSON array.
func (core *Core) SmartPlaylistPresets() string {
	return mustEncode(library.SmartPresets())
}

// AddSmartPlaylistPreset creates a smart playlist from a preset and returns it as library.SmartPlaylist JSON.
func (core *Core) AddSmartPlaylistPreset(presetID string) (string, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return "", err
	}
	playlist, err := lib.AddSmartPreset(core.ctx, presetID)
	return encodeResult(playlist, err)
}
