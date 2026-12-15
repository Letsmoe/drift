package recommend

// The vocabulary behind a vibe search. A phrase such as "rainy sunday" is cut
// into words; each known word (or two-word phrase such as "late night") stands
// for a group below. A group says how calm or energetic and how familiar or new
// the music should be, which colours the mix gets in the app (theme), which
// searches bring such songs in (queries) and which words in a song's title,
// album or artist name fit it (cues). Words in no group are plain search terms.
// Decades ("80s", "1980s", "eighties") are read by decadeOfWord, not listed here.

// Themes name the colour scheme an app gives a vibe; they are the only part of
// the interpretation the app needs besides the name.
const (
	ThemeRain      = "rain"
	ThemeSun       = "sun"
	ThemeNight     = "night"
	ThemeMorning   = "morning"
	ThemeSunset    = "sunset"
	ThemeWinter    = "winter"
	ThemeAutumn    = "autumn"
	ThemeCalm      = "calm"
	ThemeSad       = "sad"
	ThemeHappy     = "happy"
	ThemeDream     = "dream"
	ThemeAnger     = "anger"
	ThemeWorkout   = "workout"
	ThemeParty     = "party"
	ThemeFocus     = "focus"
	ThemeLove      = "love"
	ThemeDrive     = "drive"
	ThemeNostalgia = "nostalgia"
)

// vibeEntry is what one word of the vocabulary stands for.
type vibeEntry struct {
	// group tells the words of one group apart from others: "focus study"
	// counts once, not twice. Set when the vocabulary is built.
	group int
	// theme is the colour scheme; empty for words with none.
	theme string
	// energy leans the mix calm (negative) or energetic (positive), novelty
	// familiar (negative) or new; the entries of a phrase add up.
	energy  float64
	novelty float64
	// queries are the searches the word adds; cues the lower-case words of a
	// title, album or artist name that fit it, besides the word itself.
	queries []string
	cues    []string
}

// vibeGroup gives several words the same entry.
type vibeGroup struct {
	words []string
	entry vibeEntry
}

// vibeStopWords are skipped: they say nothing about the music.
var vibeStopWords = wordSet(
	"a", "an", "the", "and", "or", "of", "for", "to", "in", "on", "at", "with", "by", "my", "me", "some",
	"is", "it", "this", "that", "song", "songs", "music", "vibe", "vibes", "mix", "playlist", "tracks",
	"feeling", "mood", "moods", "time", "day", "feel", "i", "want", "make", "like",
)

// vibeVocabulary maps every known word to its entry.
var vibeVocabulary = buildVibeVocabulary()

// buildVibeVocabulary spreads the groups out over their words.
func buildVibeVocabulary() map[string]vibeEntry {
	vocabulary := map[string]vibeEntry{}
	groups := append(append(append(moodGroups, activityGroups...), weatherAndTimeGroups...), genreGroups...)
	for index, group := range groups {
		group.entry.group = index + 1
		for _, word := range group.words {
			vocabulary[word] = group.entry
		}
	}
	return vocabulary
}

// Moods.
var moodGroups = []vibeGroup{
	{
		[]string{"calm", "chill", "relaxed", "relaxing", "relax", "peaceful", "soothing", "gentle", "mellow", "tranquil", "easygoing"},
		vibeEntry{
			theme: ThemeCalm, energy: -0.6, queries: []string{"chill acoustic songs", "calm relaxing songs"},
			cues: []string{"calm", "chill", "relax", "relaxing", "peaceful", "soft", "gentle", "mellow"},
		},
	},
	{
		[]string{"sad", "melancholy", "melancholic", "heartbreak", "heartbroken", "lonely", "gloomy", "crying", "tears", "blue"},
		vibeEntry{
			theme: ThemeSad, energy: -0.5, queries: []string{"sad songs", "melancholic indie songs"},
			cues: []string{"sad", "tears", "cry", "crying", "lonely", "alone", "heartbreak", "goodbye", "blue"},
		},
	},
	{
		[]string{"happy", "joyful", "cheerful", "feelgood", "feel good", "uplifting", "good", "smile", "positive"},
		vibeEntry{
			theme: ThemeHappy, energy: 0.5, queries: []string{"happy upbeat songs", "feel good songs"},
			cues: []string{"happy", "joy", "smile", "good", "sunshine", "dance"},
		},
	},
	{
		[]string{"angry", "rage", "aggressive", "furious", "mad", "intense", "rebellious", "heavy"},
		vibeEntry{
			theme: ThemeAnger, energy: 0.9, queries: []string{"angry rock songs", "aggressive heavy songs"},
			cues: []string{"angry", "rage", "fire", "hate", "war", "scream", "mad", "fight"},
		},
	},
	{
		[]string{"dreamy", "dream", "dreaming", "ethereal", "hazy", "spacey", "surreal", "shoegaze", "floating"},
		vibeEntry{
			theme: ThemeDream, energy: -0.4, queries: []string{"dreamy ethereal songs", "dream pop songs"},
			cues: []string{"dream", "dreams", "dreamy", "cloud", "clouds", "float", "stars", "sleep"},
		},
	},
	{
		[]string{"romantic", "love", "romance", "date", "crush", "valentine", "intimate"},
		vibeEntry{
			theme: ThemeLove, energy: -0.2, queries: []string{"romantic love songs", "love songs slow"},
			cues: []string{"love", "heart", "kiss", "romance", "darling", "forever"},
		},
	},
	{
		[]string{"nostalgic", "nostalgia", "throwback", "retro", "memories", "oldies", "old"},
		vibeEntry{
			theme: ThemeNostalgia, novelty: -0.6, queries: []string{"nostalgic throwback songs", "throwback hits"},
			cues: []string{"memories", "remember", "yesterday", "old", "nostalgia", "young"},
		},
	},
	{
		[]string{"epic", "cinematic", "dramatic", "triumphant", "powerful"},
		vibeEntry{
			energy: 0.5, queries: []string{"epic cinematic music", "epic orchestral songs"},
			cues: []string{"epic", "hero", "heroes", "victory", "rise", "king"},
		},
	},
	{
		[]string{"dark", "moody", "brooding", "haunting", "gothic"},
		vibeEntry{
			theme: ThemeNight, energy: -0.2, queries: []string{"dark moody songs", "dark atmospheric songs"},
			cues: []string{"dark", "shadow", "shadows", "black", "night", "ghost"},
		},
	},
	{
		[]string{"new", "fresh", "discover", "discovery", "unknown", "hidden", "underground", "obscure", "undiscovered"},
		vibeEntry{novelty: 0.7},
	},
	{
		[]string{"familiar", "favorites", "favourites", "favs", "classics", "classic", "comfort", "usual"},
		vibeEntry{novelty: -0.7},
	},
}

// Activities.
var activityGroups = []vibeGroup{
	{
		[]string{"workout", "gym", "exercise", "training", "cardio", "lifting", "run", "running", "jog", "jogging", "pump"},
		vibeEntry{
			theme: ThemeWorkout, energy: 0.9, queries: []string{"workout songs", "gym motivation songs"},
			cues: []string{"workout", "gym", "run", "running", "pump", "power", "strong", "fight"},
		},
	},
	{
		[]string{"study", "studying", "focus", "concentration", "concentrate", "work", "working", "homework", "reading", "coding", "productivity"},
		vibeEntry{
			theme: ThemeFocus, energy: -0.6, queries: []string{"focus study music", "instrumental concentration music"},
			cues: []string{"focus", "study", "concentration", "lofi", "instrumental"},
		},
	},
	{
		[]string{"sleep", "sleeping", "bedtime", "lullaby", "insomnia", "nap"},
		vibeEntry{
			theme: ThemeNight, energy: -1, queries: []string{"sleep music", "calm lullaby songs"},
			cues: []string{"sleep", "sleeping", "lullaby", "bed", "dream", "night"},
		},
	},
	{
		[]string{"party", "club", "dance", "dancing", "banger", "bangers", "rave", "nightclub", "celebration", "pregame"},
		vibeEntry{
			theme: ThemeParty, energy: 0.9, queries: []string{"party songs", "dance party hits"},
			cues: []string{"party", "dance", "dancing", "club", "tonight", "dj"},
		},
	},
	{
		[]string{"drive", "driving", "roadtrip", "road trip", "highway", "car", "commute", "cruising", "cruise"},
		vibeEntry{
			theme: ThemeDrive, energy: 0.2, queries: []string{"driving songs", "road trip songs"},
			cues: []string{"drive", "driving", "road", "highway", "car", "ride", "cruise", "wheels"},
		},
	},
	{
		[]string{"cooking", "cook", "dinner", "kitchen", "baking", "brunch"},
		vibeEntry{
			theme: ThemeSunset, queries: []string{"cooking music", "dinner jazz songs"},
			cues: []string{"kitchen", "dinner", "cook", "cooking", "food", "sugar", "honey"},
		},
	},
	{
		[]string{"cleaning", "chores", "housework"},
		vibeEntry{energy: 0.5, queries: []string{"cleaning songs", "upbeat house cleaning songs"}},
	},
	{
		[]string{"yoga", "meditation", "meditate", "mindfulness", "spa"},
		vibeEntry{
			theme: ThemeCalm, energy: -0.8, queries: []string{"meditation music", "yoga calm music"},
			cues: []string{"meditation", "yoga", "zen", "peace", "breathe"},
		},
	},
}

// Weather, seasons and time.
var weatherAndTimeGroups = []vibeGroup{
	{
		[]string{"rain", "rainy", "raining", "drizzle", "storm", "stormy", "thunder", "thunderstorm", "umbrella", "wet"},
		vibeEntry{
			theme: ThemeRain, energy: -0.5, queries: []string{"rainy day songs", "cozy rainy day acoustic"},
			cues: []string{"rain", "rainy", "storm", "thunder", "umbrella", "drops", "grey", "gray"},
		},
	},
	{
		[]string{"sunny", "sun", "sunshine", "sunlit"},
		vibeEntry{
			theme: ThemeSun, energy: 0.4, queries: []string{"sunny day songs", "sunshine feel good songs"},
			cues: []string{"sun", "sunny", "sunshine", "sunlight", "light", "bright", "golden"},
		},
	},
	{
		[]string{"summer", "summertime", "hot", "tropical", "beach", "holiday", "vacation", "pool", "bbq"},
		vibeEntry{
			theme: ThemeSun, energy: 0.4, queries: []string{"summer songs", "summer beach songs"},
			cues: []string{"summer", "beach", "sun", "tropical", "paradise", "ocean", "sea"},
		},
	},
	{
		[]string{"winter", "snow", "snowy", "cold", "frozen", "frost", "december"},
		vibeEntry{
			theme: ThemeWinter, energy: -0.4, queries: []string{"winter songs", "cozy winter songs"},
			cues: []string{"winter", "snow", "cold", "frozen", "ice", "frost", "december"},
		},
	},
	{
		[]string{"autumn", "cozy", "cosy", "october", "leaves", "fireplace"},
		vibeEntry{
			theme: ThemeAutumn, energy: -0.4, queries: []string{"cozy autumn songs", "cozy acoustic songs"},
			cues: []string{"autumn", "cozy", "leaves", "fire", "october", "november"},
		},
	},
	{
		[]string{"night", "nighttime", "midnight", "nocturnal", "moon", "moonlight", "stars", "tonight"},
		vibeEntry{
			theme: ThemeNight, energy: -0.3, queries: []string{"late night songs", "midnight chill songs"},
			cues: []string{"night", "midnight", "moon", "moonlight", "stars", "dark"},
		},
	},
	{
		[]string{"late night", "after dark"},
		vibeEntry{
			theme: ThemeNight, energy: -0.2, queries: []string{"late night songs", "late night drive songs"},
			cues: []string{"night", "late", "midnight", "dark", "city"},
		},
	},
	{
		[]string{"morning", "sunrise", "dawn", "breakfast", "coffee", "wake", "waking"},
		vibeEntry{
			theme: ThemeMorning, energy: 0.1, queries: []string{"good morning songs", "coffee morning acoustic songs"},
			cues: []string{"morning", "sunrise", "dawn", "coffee", "wake", "sun", "breakfast"},
		},
	},
	{
		[]string{"sunday morning"},
		vibeEntry{
			theme: ThemeMorning, energy: -0.3, queries: []string{"sunday morning songs", "lazy sunday morning songs"},
			cues: []string{"sunday", "morning", "coffee", "lazy"},
		},
	},
	{
		[]string{"sunday", "lazy", "weekend"},
		vibeEntry{
			theme: ThemeCalm, energy: -0.3, queries: []string{"lazy sunday songs"},
			cues: []string{"sunday", "lazy", "slow", "easy"},
		},
	},
	{
		[]string{"friday", "saturday"},
		vibeEntry{
			theme: ThemeParty, energy: 0.5, queries: []string{"friday night songs"},
			cues: []string{"friday", "saturday", "weekend", "tonight", "night"},
		},
	},
	{
		[]string{"evening", "sunset", "dusk", "twilight", "golden hour", "sundown"},
		vibeEntry{
			theme: ThemeSunset, energy: -0.1, queries: []string{"sunset songs", "evening chill songs"},
			cues: []string{"sunset", "evening", "dusk", "twilight", "golden", "sundown"},
		},
	},
	{
		[]string{"afternoon"},
		vibeEntry{
			theme: ThemeSun, energy: 0.1, queries: []string{"afternoon songs"},
			cues: []string{"afternoon", "sun", "light"},
		},
	},
}

// Genres. A genre leans the energy and searches for its songs; the theme is
// left to the other words of the phrase unless the genre has a clear one.
var genreGroups = []vibeGroup{
	{[]string{"lofi", "lo fi"}, vibeEntry{theme: ThemeFocus, energy: -0.7, queries: []string{"lofi beats", "lofi hip hop chill"}}},
	{[]string{"jazz"}, vibeEntry{theme: ThemeNight, energy: -0.3, queries: []string{"jazz songs", "smooth jazz"}}},
	{
		[]string{"classical", "orchestra", "symphony"},
		vibeEntry{theme: ThemeFocus, energy: -0.5, queries: []string{"classical piano music", "classical music"}, cues: []string{"sonata", "piano", "symphony"}},
	},
	{[]string{"piano"}, vibeEntry{energy: -0.6, queries: []string{"piano songs", "solo piano music"}}},
	{[]string{"acoustic", "unplugged"}, vibeEntry{energy: -0.5, queries: []string{"acoustic songs"}}},
	{[]string{"ambient"}, vibeEntry{energy: -0.8, queries: []string{"ambient music"}}},
	{[]string{"instrumental"}, vibeEntry{energy: -0.3, queries: []string{"instrumental music"}}},
	{[]string{"rock"}, vibeEntry{energy: 0.5, queries: []string{"rock songs"}}},
	{[]string{"pop"}, vibeEntry{energy: 0.2, queries: []string{"pop hits"}}},
	{[]string{"hip hop", "hiphop", "rap"}, vibeEntry{energy: 0.5, queries: []string{"hip hop songs"}}},
	{[]string{"r b", "rnb"}, vibeEntry{theme: ThemeLove, energy: -0.1, queries: []string{"r&b songs"}}},
	{[]string{"techno", "house", "edm", "electronic", "trance"}, vibeEntry{theme: ThemeParty, energy: 0.8, queries: []string{"electronic dance songs"}}},
	{[]string{"drum bass", "dubstep"}, vibeEntry{energy: 0.9, queries: []string{"drum and bass"}}},
	{[]string{"metal"}, vibeEntry{theme: ThemeAnger, energy: 0.9, queries: []string{"metal songs"}}},
	{[]string{"punk"}, vibeEntry{theme: ThemeAnger, energy: 0.8, queries: []string{"punk songs"}}},
	{[]string{"country"}, vibeEntry{energy: 0.3, queries: []string{"country songs"}}},
	{[]string{"blues"}, vibeEntry{theme: ThemeNight, energy: -0.3, queries: []string{"blues songs"}}},
	{[]string{"soul"}, vibeEntry{energy: -0.1, queries: []string{"soul songs"}}},
	{[]string{"funk", "disco"}, vibeEntry{theme: ThemeParty, energy: 0.6, queries: []string{"funk disco songs"}}},
	{[]string{"reggae"}, vibeEntry{theme: ThemeSun, energy: 0.1, queries: []string{"reggae songs"}}},
	{[]string{"indie"}, vibeEntry{queries: []string{"indie songs"}}},
	{[]string{"folk"}, vibeEntry{theme: ThemeAutumn, energy: -0.3, queries: []string{"folk songs"}}},
	{[]string{"latin", "reggaeton"}, vibeEntry{theme: ThemeParty, energy: 0.5, queries: []string{"latin songs"}}},
	{[]string{"k pop", "kpop"}, vibeEntry{energy: 0.5, queries: []string{"k-pop songs"}}},
}

// decadeWords are the decades people name in words.
var decadeWords = map[string]int{
	"fifties": 1950, "sixties": 1960, "seventies": 1970, "eighties": 1980, "nineties": 1990,
	"noughties": 2000, "aughts": 2000,
}
