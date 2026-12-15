package exports

import (
	"bytes"
	"encoding/csv"
	"strings"
)

var utf8ByteOrderMark = []byte{0xEF, 0xBB, 0xBF}

// byteOrderMarkText is the same mark as a string, for a header cell that kept it.
var byteOrderMarkText = string(utf8ByteOrderMark)

// table is rows under a header, read by column name so exports with more,
// fewer or reordered columns still read.
type table struct {
	columns map[string]int
	rows    [][]string
}

func newTable(header []string, rows [][]string) table {
	columns := map[string]int{}
	for index, name := range header {
		key := normalizeHeader(name)
		_, seen := columns[key]
		if key != "" && !seen {
			columns[key] = index
		}
	}
	return table{columns: columns, rows: rows}
}

func normalizeHeader(name string) string {
	return strings.ToLower(strings.TrimSpace(strings.Trim(name, byteOrderMarkText)))
}

// parseCSVTable reads a CSV whose first row is the header. It keeps the rows
// up to the first malformed one.
func parseCSVTable(data []byte) table {
	reader := csv.NewReader(bytes.NewReader(bytes.TrimPrefix(data, utf8ByteOrderMark)))
	reader.LazyQuotes = true
	reader.FieldsPerRecord = -1
	header, err := reader.Read()
	if err != nil {
		return table{columns: map[string]int{}}
	}
	return newTable(header, readCSVRecords(reader))
}

func readCSVRecords(reader *csv.Reader) [][]string {
	records := [][]string{}
	for {
		record, err := reader.Read()
		if err != nil {
			return records
		}
		records = append(records, record)
	}
}

// has reports whether the table has a column with any of the names.
func (source table) has(names ...string) bool {
	return source.indexOf(names...) >= 0
}

func (source table) indexOf(names ...string) int {
	for _, name := range names {
		index, found := source.columns[name]
		if found {
			return index
		}
	}
	return -1
}

// value is the trimmed cell of the first named column the table has; empty
// when no such column exists or the row is shorter.
func (source table) value(row []string, names ...string) string {
	index := source.indexOf(names...)
	if index < 0 || index >= len(row) {
		return ""
	}
	return strings.TrimSpace(row[index])
}
