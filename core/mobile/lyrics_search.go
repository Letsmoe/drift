package mobile

import "github.com/letsmoe/drift/core/lyrics"

// SearchLyrics finds songs by a remembered line of their lyrics and returns
// []lyrics.Match JSON: songs whose lyrics hold the line first, each with the matching
// line as a snippet, then YouTube Music's other guesses without one. allowLRCLIB lets the
// core read lyrics from lrclib.net for songs YouTube has none for (a user setting, off
// by default). It is not recorded in the search history.
func (core *Core) SearchLyrics(query string, allowLRCLIB bool) (string, error) {
	matches, err := core.lyricsSearch.Search(core.ctx, query, lyrics.Options{AllowLRCLIB: allowLRCLIB})
	return encodeResult(matches, err)
}
