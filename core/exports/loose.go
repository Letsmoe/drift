package exports

import (
	"bytes"
	"encoding/json"
	"slices"
	"strings"
	"time"
	"unicode"
)

// looseObject is a JSON object whose keys are compared without case, spaces
// or punctuation, so "Track Identifier" and "trackIdentifier" are one key.
type looseObject map[string]any

func normalizeKey(key string) string {
	var builder strings.Builder
	for _, character := range key {
		if unicode.IsLetter(character) || unicode.IsDigit(character) {
			builder.WriteRune(unicode.ToLower(character))
		}
	}
	return builder.String()
}

// decodeObjects reads a JSON array of objects, or an object holding one as
// its first array value. Anything else gives no objects.
func decodeObjects(data []byte) []looseObject {
	decoder := json.NewDecoder(bytes.NewReader(bytes.TrimPrefix(data, utf8ByteOrderMark)))
	decoder.UseNumber()
	var parsed any
	err := decoder.Decode(&parsed)
	if err != nil {
		return nil
	}
	switch value := parsed.(type) {
	case []any:
		return objectsOf(value)
	case map[string]any:
		return objectsOf(firstArray(value))
	default:
		return nil
	}
}

func firstArray(container map[string]any) []any {
	keys := make([]string, 0, len(container))
	for key := range container {
		keys = append(keys, key)
	}
	slices.Sort(keys)
	for _, key := range keys {
		array, isArray := container[key].([]any)
		if isArray {
			return array
		}
	}
	return nil
}

func objectsOf(values []any) []looseObject {
	objects := make([]looseObject, 0, len(values))
	for _, value := range values {
		raw, isObject := value.(map[string]any)
		if isObject {
			objects = append(objects, newLooseObject(raw))
		}
	}
	return objects
}

func newLooseObject(raw map[string]any) looseObject {
	object := looseObject{}
	for key, value := range raw {
		object[normalizeKey(key)] = value
	}
	return object
}

// text is the first non-empty scalar among the named keys, as text.
func (object looseObject) text(names ...string) string {
	for _, name := range names {
		text := scalarText(object[name])
		if text != "" {
			return text
		}
	}
	return ""
}

func scalarText(value any) string {
	switch scalar := value.(type) {
	case string:
		return strings.TrimSpace(scalar)
	case json.Number:
		return scalar.String()
	default:
		return ""
	}
}

// number is the first positive integer among the named keys.
func (object looseObject) number(names ...string) int {
	for _, name := range names {
		number, isNumber := object[name].(json.Number)
		if !isNumber {
			continue
		}
		value, err := number.Int64()
		if err == nil && value > 0 {
			return int(value)
		}
	}
	return 0
}

// flag reads a boolean key; "true" in text counts too.
func (object looseObject) flag(name string) bool {
	switch value := object[name].(type) {
	case bool:
		return value
	case string:
		return strings.EqualFold(strings.TrimSpace(value), "true")
	default:
		return false
	}
}

// timeLayouts are the date formats the exports use.
var timeLayouts = []string{
	time.RFC3339,
	"2006-01-02 15:04:05",
	"2006-01-02T15:04:05",
	"2 Jan 2006, 15:04",
	"2 Jan 2006 15:04",
	"2006-01-02",
	"20060102",
	"01/02/2006",
}

// parseLooseTime reads a date in any of the export formats, as UTC.
func parseLooseTime(text string) (time.Time, bool) {
	text = strings.TrimSpace(text)
	for _, layout := range timeLayouts {
		parsed, err := time.ParseInLocation(layout, text, time.UTC)
		if err == nil {
			return parsed.UTC(), true
		}
	}
	return time.Time{}, false
}

// splitNames splits an artist line at commas and semicolons.
func splitNames(line string) []string {
	names := []string{}
	for _, part := range strings.FieldsFunc(line, func(character rune) bool { return character == ',' || character == ';' }) {
		part = strings.TrimSpace(part)
		if part != "" {
			names = append(names, part)
		}
	}
	return names
}
