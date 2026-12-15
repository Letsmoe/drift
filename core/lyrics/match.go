package lyrics

import (
	"strings"
	"unicode"

	"github.com/letsmoe/drift/core/music"
)

const (
	// minimumLineScore is the share of the query's words, in order, a window of lines
	// must contain to count as the remembered line.
	minimumLineScore = 0.7
	// maximumWindowLines is how many consecutive lines a remembered phrase may span.
	maximumWindowLines = 2
)

// lineMatch is the best window of lyric lines for a query.
type lineMatch struct {
	score     float64
	lineIndex int
	snippet   string
	startMs   int64
}

// matchLines finds the lines of lyrics that hold the query's words in order. The bool
// is false when no window reaches minimumLineScore.
func matchLines(query string, lines []music.LyricLine) (lineMatch, bool) {
	queryWords := lyricWords(query)
	if len(queryWords) == 0 {
		return lineMatch{}, false
	}
	var best lineMatch
	found := false
	for windowSize := 1; windowSize <= maximumWindowLines; windowSize++ {
		for start := 0; start+windowSize <= len(lines); start++ {
			candidate, ok := scoreWindow(queryWords, lines[start:start+windowSize], start)
			if !ok {
				continue
			}
			// A longer window only wins by scoring higher, so a phrase inside one line
			// is not stretched over two.
			if !found || candidate.score > best.score {
				best = candidate
				found = true
			}
		}
	}
	return best, found
}

func scoreWindow(queryWords []string, window []music.LyricLine, start int) (lineMatch, bool) {
	var windowWords []string
	texts := make([]string, 0, len(window))
	for _, line := range window {
		windowWords = append(windowWords, lyricWords(line.Text)...)
		text := strings.TrimSpace(line.Text)
		if text != "" {
			texts = append(texts, text)
		}
	}
	score := float64(commonSubsequenceLength(queryWords, windowWords)) / float64(len(queryWords))
	if score < minimumLineScore {
		return lineMatch{}, false
	}
	return lineMatch{
		score:     score,
		lineIndex: start,
		snippet:   strings.Join(texts, " "),
		startMs:   window[0].StartMs,
	}, true
}

// lyricWords lower-cases text and splits it into words; punctuation is dropped and
// apostrophes vanish inside a word ("don't" becomes "dont") so quotes do not matter.
func lyricWords(text string) []string {
	var words []string
	var word strings.Builder
	flush := func() {
		if word.Len() > 0 {
			words = append(words, word.String())
			word.Reset()
		}
	}
	for _, character := range strings.ToLower(text) {
		switch {
		case unicode.IsLetter(character) || unicode.IsDigit(character):
			word.WriteRune(character)
		case character == '\'' || character == '’' || character == '`':
			continue
		default:
			flush()
		}
	}
	flush()
	return words
}

// commonSubsequenceLength is the length of the longest run of words both slices share
// in the same order, with gaps allowed.
func commonSubsequenceLength(first, second []string) int {
	previous := make([]int, len(second)+1)
	for _, firstWord := range first {
		current := make([]int, len(second)+1)
		for column, secondWord := range second {
			if firstWord == secondWord {
				current[column+1] = previous[column] + 1
				continue
			}
			current[column+1] = max(previous[column+1], current[column])
		}
		previous = current
	}
	return previous[len(second)]
}
