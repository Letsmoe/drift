package recommend

import (
	"errors"
	"regexp"
	"strconv"
	"strings"
	"unicode"
	"unicode/utf8"
)

var (
	// ErrVibeEmpty is returned when a phrase found no song at all.
	ErrVibeEmpty = errors.New("recommend: no songs found for that vibe")
	// ErrVibePhrase is returned for a blank phrase.
	ErrVibePhrase = errors.New("recommend: a vibe needs a phrase")
)

// Vibe is what a free-text phrase such as "rainy sunday" stands for: a name,
// the colour themes, a temporary steering and the searches that bring songs
// in. It is a plain value, computed from the phrase alone by InterpretVibe.
type Vibe struct {
	// Phrase is the phrase as asked, with its whitespace tidied.
	Phrase string `json:"phrase"`
	// Name is the title of the mix: "Rainy Sunday".
	Name string `json:"name"`
	// Themes name the colour schemes of the known words, in the order they
	// appear in the phrase, without repeats; empty when no word has one.
	Themes []string `json:"themes"`
	// Steering is the lean the phrase puts on the ranking. It replaces the
	// user's own steering for this mix and is never stored.
	Steering Steering `json:"steering"`
	// Decade is the first year of a named decade ("80s" gives 1980); 0 when
	// the phrase names none.
	Decade int `json:"decade"`
	// Queries are the song searches, the phrase first.
	Queries []string `json:"queries"`
	// Known are the words and decades of the phrase the vocabulary knows. A
	// phrase with none is only a search, which apps use to decide whether to
	// offer a mix.
	Known []string `json:"known"`
	// Terms are the words the vocabulary does not know; they stay in the
	// searches as they are.
	Terms []string `json:"terms"`
	// Cues are the lower-case words that make a song's title, album or artist
	// fit the vibe.
	Cues []string `json:"cues"`
}

// vibeDecadePattern matches "80s", "00s" and "1980s".
var vibeDecadePattern = regexp.MustCompile(`^(\d{2}|\d{4})s$`)

// InterpretVibe reads a phrase against the vocabulary. Known words add their
// themes, steering, searches and cue words; a decade sets Decade; the rest are
// plain search terms.
func InterpretVibe(phrase string) Vibe {
	tidied := tidyPhrase(phrase)
	vibe := Vibe{Phrase: tidied, Name: vibeName(tidied), Themes: []string{}, Queries: []string{}, Known: []string{}, Terms: []string{}, Cues: []string{}}
	if tidied == "" {
		return vibe
	}
	entries := []vibeEntry{}
	for _, token := range vibeTokens(tidied) {
		entries = vibe.read(token, entries)
	}
	vibe.Steering = Steering{Novelty: sumOf(entries, novelty), Energy: sumOf(entries, energy)}.clamped()
	vibe.Queries = vibeQueries(vibe, entries)
	vibe.Cues = vibeCues(vibe, entries)
	return vibe
}

// read adds one token to the vibe and returns the entries found so far.
func (vibe *Vibe) read(token string, entries []vibeEntry) []vibeEntry {
	entry, known := vibeVocabulary[token]
	if known {
		vibe.Known = append(vibe.Known, token)
		vibe.addTheme(entry.theme)
		vibe.Cues = append(vibe.Cues, strings.Fields(token)...)
		if containsGroup(entries, entry.group) {
			return entries
		}
		return append(entries, entry)
	}
	decade := decadeOfWord(token)
	if decade != 0 {
		vibe.Known = append(vibe.Known, token)
		vibe.Decade = decade
		vibe.addTheme(decadeTheme(decade))
		return entries
	}
	vibe.Terms = append(vibe.Terms, token)
	return entries
}

// containsGroup reports whether an entry of the vocabulary group was read
// already, so two words of one group do not count twice.
func containsGroup(entries []vibeEntry, group int) bool {
	for _, entry := range entries {
		if entry.group == group {
			return true
		}
	}
	return false
}

// addTheme appends a theme once; empty themes are ignored.
func (vibe *Vibe) addTheme(theme string) {
	if theme == "" {
		return
	}
	for _, existing := range vibe.Themes {
		if existing == theme {
			return
		}
	}
	vibe.Themes = append(vibe.Themes, theme)
}

// decadeTheme is the colour scheme of a decade: the past is nostalgic.
func decadeTheme(decade int) string {
	if decade < 2010 {
		return ThemeNostalgia
	}
	return ""
}

func energy(entry vibeEntry) float64  { return entry.energy }
func novelty(entry vibeEntry) float64 { return entry.novelty }

// sumOf adds up one number of every entry.
func sumOf(entries []vibeEntry, pick func(vibeEntry) float64) float64 {
	total := 0.0
	for _, entry := range entries {
		total += pick(entry)
	}
	return total
}

// tidyPhrase collapses whitespace and cuts the phrase to vibeMaxPhraseLength.
func tidyPhrase(phrase string) string {
	tidied := strings.Join(strings.Fields(phrase), " ")
	if utf8.RuneCountInString(tidied) <= vibeMaxPhraseLength {
		return tidied
	}
	return strings.TrimSpace(string([]rune(tidied)[:vibeMaxPhraseLength]))
}

// vibeName capitalizes every word of the phrase: "late night drive" becomes
// "Late Night Drive".
func vibeName(phrase string) string {
	words := strings.Fields(phrase)
	for index, word := range words {
		first, size := utf8.DecodeRuneInString(word)
		words[index] = string(unicode.ToUpper(first)) + word[size:]
	}
	return strings.Join(words, " ")
}

// vibeTokens cuts a phrase into the vocabulary's units: stop words dropped,
// and a pair of words that the vocabulary knows as one ("late night") joined.
func vibeTokens(phrase string) []string {
	words := []string{}
	for _, word := range wordsOf(phrase) {
		if !vibeStopWords[word] {
			words = append(words, word)
		}
	}
	tokens := []string{}
	for index := 0; index < len(words); index++ {
		if index+1 < len(words) && isKnownPair(words[index], words[index+1]) {
			tokens = append(tokens, words[index]+" "+words[index+1])
			index++
			continue
		}
		tokens = append(tokens, words[index])
	}
	return tokens
}

// isKnownPair reports whether two neighbouring words are one vocabulary entry.
func isKnownPair(first, second string) bool {
	_, known := vibeVocabulary[first+" "+second]
	return known
}

// decadeOfWord reads "80s", "1980s" and "eighties" as the first year of the
// decade; 0 for any other word. Two digits from 30 up are the 1900s, below
// that the 2000s ("10s" is 2010).
func decadeOfWord(word string) int {
	named, found := decadeWords[word]
	if found {
		return named
	}
	if !vibeDecadePattern.MatchString(word) {
		return 0
	}
	year, err := strconv.Atoi(strings.TrimSuffix(word, "s"))
	if err != nil || year%10 != 0 {
		return 0
	}
	if len(word) == 5 {
		return year
	}
	if year >= 30 {
		return 1900 + year
	}
	return 2000 + year
}

// vibeQueries lists the song searches, at most vibeMaxQueries: the phrase
// first, a decade search when one is named, the unknown words on their own
// next to known ones, then the searches of the entries, each entry's first
// before any entry's second.
func vibeQueries(vibe Vibe, entries []vibeEntry) []string {
	queries := newQueryList()
	queries.add(vibe.Phrase)
	if vibe.Decade != 0 {
		queries.add(decadeQuery(vibe))
	}
	if len(vibe.Terms) > 0 && len(entries) > 0 {
		queries.add(strings.Join(vibe.Terms, " ") + " songs")
	}
	for depth := 0; depth < vibeQueriesPerEntry; depth++ {
		for _, entry := range entries {
			queries.addAt(entry.queries, depth)
		}
	}
	if len(entries) == 0 && vibe.Decade == 0 {
		queries.add(vibe.Phrase + " songs")
	}
	return queries.list
}

// decadeQuery searches the decade together with the phrase's unknown words:
// "1980s songs" or "1980s paris songs".
func decadeQuery(vibe Vibe) string {
	parts := []string{strconv.Itoa(vibe.Decade) + "s"}
	parts = append(parts, vibe.Terms...)
	parts = append(parts, "songs")
	return strings.Join(parts, " ")
}

// queryList collects distinct queries up to vibeMaxQueries.
type queryList struct {
	list []string
	seen map[string]bool
}

func newQueryList() *queryList {
	return &queryList{list: []string{}, seen: map[string]bool{}}
}

// add appends a query unless it is blank, a repeat or one too many.
func (queries *queryList) add(query string) {
	key := strings.ToLower(query)
	if query == "" || queries.seen[key] || len(queries.list) >= vibeMaxQueries {
		return
	}
	queries.seen[key] = true
	queries.list = append(queries.list, query)
}

// addAt appends the query at index of the candidates, when there is one.
func (queries *queryList) addAt(candidates []string, index int) {
	if index < len(candidates) {
		queries.add(candidates[index])
	}
}

// vibeCues collects the words that fit the vibe: the phrase's known words
// themselves, their entries' cues and the unknown words. How calm or energetic
// a song looks is judged separately by energyOf.
func vibeCues(vibe Vibe, entries []vibeEntry) []string {
	cues := newCueSet()
	cues.add(vibe.Cues...)
	for _, entry := range entries {
		cues.add(entry.cues...)
	}
	cues.add(vibe.Terms...)
	return cues.list
}

// cueSet collects distinct words.
type cueSet struct {
	list []string
	seen map[string]bool
}

func newCueSet() *cueSet {
	return &cueSet{list: []string{}, seen: map[string]bool{}}
}

func (cues *cueSet) add(words ...string) {
	for _, word := range words {
		if cues.seen[word] {
			continue
		}
		cues.seen[word] = true
		cues.list = append(cues.list, word)
	}
}
