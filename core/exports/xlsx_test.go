package exports

import (
	"encoding/xml"
	"fmt"
	"strings"
	"testing"
)

type testSheet struct {
	name string
	rows [][]string
}

// workbookOf builds an .xlsx the way spreadsheet programs do: the strings of
// every sheet are shared, except those of a sheet named "inline", which keeps
// them in the cells. A cell of "#" followed by digits is a number.
func workbookOf(t *testing.T, sheets []testSheet) []byte {
	t.Helper()
	shared := &sharedStringBuilder{}
	files := map[string][]byte{}
	var sheetEntries, relationships strings.Builder
	for index, source := range sheets {
		id := index + 1
		fmt.Fprintf(&sheetEntries, `<sheet name="%s" sheetId="%d" r:id="rId%d"/>`, escapeXML(source.name), id, id)
		fmt.Fprintf(&relationships, `<Relationship Id="rId%d" Type="worksheet" Target="/xl/worksheets/sheet%d.xml"/>`, id, id)
		files[fmt.Sprintf("xl/worksheets/sheet%d.xml", id)] = []byte(worksheetOf(source, shared))
	}
	files["xl/workbook.xml"] = []byte(`<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" ` +
		`xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>` + sheetEntries.String() + `</sheets></workbook>`)
	files["xl/_rels/workbook.xml.rels"] = []byte(`<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">` + relationships.String() + `</Relationships>`)
	files["xl/sharedStrings.xml"] = []byte(shared.xml())
	return zipOf(t, files)
}

type sharedStringBuilder struct {
	texts []string
}

func (builder *sharedStringBuilder) index(text string) int {
	builder.texts = append(builder.texts, text)
	return len(builder.texts) - 1
}

func (builder *sharedStringBuilder) xml() string {
	var result strings.Builder
	result.WriteString(`<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">`)
	for position, text := range builder.texts {
		if position%2 == 0 {
			fmt.Fprintf(&result, `<si><t>%s</t></si>`, escapeXML(text))
			continue
		}
		// Rich text: the same string in two runs.
		middle := len(text) / 2
		fmt.Fprintf(&result, `<si><r><t>%s</t></r><r><t>%s</t></r></si>`, escapeXML(text[:middle]), escapeXML(text[middle:]))
	}
	result.WriteString(`</sst>`)
	return result.String()
}

func worksheetOf(source testSheet, shared *sharedStringBuilder) string {
	var result strings.Builder
	result.WriteString(`<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>`)
	for rowIndex, row := range source.rows {
		fmt.Fprintf(&result, `<row r="%d">`, rowIndex+1)
		for columnIndex, text := range row {
			result.WriteString(cellOf(source.name == "inline", rowIndex, columnIndex, text, shared))
		}
		result.WriteString(`</row>`)
	}
	result.WriteString(`</sheetData></worksheet>`)
	return result.String()
}

func cellOf(inline bool, rowIndex, columnIndex int, text string, shared *sharedStringBuilder) string {
	reference := fmt.Sprintf("%c%d", 'A'+columnIndex, rowIndex+1)
	if text == "" {
		return ""
	}
	if strings.HasPrefix(text, "#") {
		return fmt.Sprintf(`<c r="%s"><v>%s</v></c>`, reference, strings.TrimPrefix(text, "#"))
	}
	if inline {
		return fmt.Sprintf(`<c r="%s" t="inlineStr"><is><t>%s</t></is></c>`, reference, escapeXML(text))
	}
	return fmt.Sprintf(`<c r="%s" t="s"><v>%d</v></c>`, reference, shared.index(text))
}

func escapeXML(text string) string {
	var buffer strings.Builder
	err := xml.EscapeText(&buffer, []byte(text))
	if err != nil {
		return text
	}
	return buffer.String()
}

// deezerWorkbook is laid out as Deezer's personal data download is: numbered
// sheets, one row per track in "playlistCreated" with two playlists of one
// name, and an account sheet that must not be read.
func deezerWorkbook(t *testing.T) []byte {
	t.Helper()
	return workbookOf(t, []testSheet{
		{name: "1_creationData", rows: [][]string{{"Email", "Birth Date"}, {"someone@example.com", "1990-01-01"}}},
		{name: "4_favoriteArtist", rows: [][]string{{"Artist Name", "Link"}, {"Portishead", "www.deezer.com/artist/1"}}},
		{name: "5_favoriteAlbum", rows: [][]string{{"Album Title", "Artists", "Link"}, {"Discovery", "Daft Punk", "www.deezer.com/album/302127"}}},
		{name: "8_favoriteSong", rows: [][]string{
			{"Song Title", "Artists", "Album Title", "ISRC", "Link"},
			{"Glory Box", "Portishead", "Dummy", "GBUM70500141", "www.deezer.com/track/3135556"},
			{"Roads", "Portishead", "Dummy", "GBUM70500137", "www.deezer.com/track/3135553"},
		}},
		{name: "11_playlistCreated", rows: [][]string{
			{"Playlist Title", "Playlist Link", "Status", "Song Title", "Artists", "Album Title", "ISRC", "Track Link"},
			{"Evening", "www.deezer.com/playlist/1", "Public", "Roads", "Portishead", "Dummy", "GBUM70500137", "www.deezer.com/track/3135553"},
			{"Evening", "www.deezer.com/playlist/2", "Private", "Glory Box", "Portishead", "Dummy", "", "www.deezer.com/track/3135556"},
			{"Evening", "www.deezer.com/playlist/1", "Public", "Glory Box", "Portishead", "Dummy", "GBUM70500141", "www.deezer.com/track/3135556"},
		}},
		{name: "inline", rows: [][]string{{"x"}}},
		{name: "10_listeningHistory", rows: [][]string{
			{"Song Title", "Artist", "ISRC", "Album Title", "IP Address", "Listening Time", "Platform Name", "Platform Model", "Date"},
			{"Roads", "Portishead", "GBUM70500137", "Dummy", "", "#215", "web", "", "2024-10-24 23:00:00"},
			{"Glory Box", "Portishead", "", "Dummy", "", "#-1", "android", "", "2024-10-25 08:30:00"},
		}},
	})
}

func TestReadWorkbookReadsInlineAndSharedStrings(t *testing.T) {
	data := workbookOf(t, []testSheet{
		{name: "shared", rows: [][]string{{"a", "b"}, {"first", "second text"}}},
		{name: "inline", rows: [][]string{{"a", "b"}, {"1", "", "c"}}},
	})
	sheets, err := readWorkbook(data, func(string) bool { return true })
	if err != nil {
		t.Fatalf("read: %v", err)
	}
	if len(sheets) != 2 || sheets[0].rows[1][1] != "second text" {
		t.Errorf("shared sheet = %+v, want rich text runs joined", sheets[0].rows)
	}
	if len(sheets[1].rows[1]) != 3 || sheets[1].rows[1][0] != "1" || sheets[1].rows[1][1] != "" || sheets[1].rows[1][2] != "c" {
		t.Errorf("inline row = %q, want the gap kept so columns stay in place", sheets[1].rows[1])
	}
}

func TestColumnIndex(t *testing.T) {
	cases := map[string]int{"A1": 0, "B7": 1, "Z3": 25, "AA1": 26, "AB10": 27, "": 0}
	for reference, want := range cases {
		if got := columnIndex(reference); got != want {
			t.Errorf("columnIndex(%q) = %d, want %d", reference, got, want)
		}
	}
}
