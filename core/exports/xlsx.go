package exports

import (
	"archive/zip"
	"bytes"
	"encoding/xml"
	"errors"
	"fmt"
	"io"
	"strconv"
	"strings"
)

// errNotWorkbook means the data is not an .xlsx workbook.
var errNotWorkbook = errors.New("exports: not an xlsx workbook")

// sheet is one worksheet as rows of text cells; the first row is the header.
type sheet struct {
	name string
	rows [][]string
}

// asTable reads the first row as the header.
func (source sheet) asTable() table {
	if len(source.rows) == 0 {
		return newTable(nil, nil)
	}
	return newTable(source.rows[0], source.rows[1:])
}

type workbookXML struct {
	Sheets []struct {
		Name string `xml:"name,attr"`
		ID   string `xml:"id,attr"`
	} `xml:"sheets>sheet"`
}

type relationshipsXML struct {
	Items []struct {
		ID     string `xml:"Id,attr"`
		Target string `xml:"Target,attr"`
	} `xml:"Relationship"`
}

type richTextXML struct {
	Text string `xml:"t"`
	Runs []struct {
		Text string `xml:"t"`
	} `xml:"r"`
}

func (rich richTextXML) String() string {
	var builder strings.Builder
	builder.WriteString(rich.Text)
	for _, run := range rich.Runs {
		builder.WriteString(run.Text)
	}
	return builder.String()
}

type sharedStringsXML struct {
	Items []richTextXML `xml:"si"`
}

type worksheetXML struct {
	Rows []struct {
		Cells []struct {
			Reference string      `xml:"r,attr"`
			Type      string      `xml:"t,attr"`
			Value     string      `xml:"v"`
			Inline    richTextXML `xml:"is"`
		} `xml:"c"`
	} `xml:"sheetData>row"`
}

// readWorkbook reads the worksheets wanted(name) accepts from an .xlsx file:
// a zip of XML parts with the strings shared between the sheets. Formulas,
// styles and dates are not interpreted, only the cells' text.
func readWorkbook(data []byte, wanted func(name string) bool) ([]sheet, error) {
	archive, err := zip.NewReader(bytes.NewReader(data), int64(len(data)))
	if err != nil {
		return nil, errNotWorkbook
	}
	parts := map[string]*zip.File{}
	for _, entry := range archive.File {
		parts[strings.ToLower(entry.Name)] = entry
	}
	var workbook workbookXML
	err = decodePart(parts, "xl/workbook.xml", &workbook)
	if err != nil {
		return nil, errNotWorkbook
	}
	targets, err := sheetTargets(parts)
	if err != nil {
		return nil, err
	}
	shared, err := sharedStrings(parts)
	if err != nil {
		return nil, err
	}
	sheets := []sheet{}
	for _, entry := range workbook.Sheets {
		if !wanted(entry.Name) {
			continue
		}
		rows, err := readWorksheet(parts, targets[entry.ID], shared)
		if err != nil {
			return nil, err
		}
		sheets = append(sheets, sheet{name: entry.Name, rows: rows})
	}
	return sheets, nil
}

func decodePart(parts map[string]*zip.File, name string, into any) error {
	entry, found := parts[strings.ToLower(name)]
	if !found {
		return fmt.Errorf("exports: workbook part %s is missing", name)
	}
	reader, err := entry.Open()
	if err != nil {
		return fmt.Errorf("exports: open %s: %w", name, err)
	}
	defer func() { _ = reader.Close() }()
	err = xml.NewDecoder(io.LimitReader(reader, maxFileBytes)).Decode(into)
	if err != nil {
		return fmt.Errorf("exports: read %s: %w", name, err)
	}
	return nil
}

// sheetTargets maps a relationship ID to the worksheet part's path.
func sheetTargets(parts map[string]*zip.File) (map[string]string, error) {
	var relationships relationshipsXML
	err := decodePart(parts, "xl/_rels/workbook.xml.rels", &relationships)
	if err != nil {
		return nil, err
	}
	targets := map[string]string{}
	for _, item := range relationships.Items {
		targets[item.ID] = resolveTarget(item.Target)
	}
	return targets, nil
}

// resolveTarget turns a relationship target, relative to xl/ or absolute in
// the package, into a package path.
func resolveTarget(target string) string {
	if strings.HasPrefix(target, "/") {
		return strings.TrimPrefix(target, "/")
	}
	return "xl/" + target
}

// sharedStrings reads the string table; a workbook without one only has
// inline strings and numbers.
func sharedStrings(parts map[string]*zip.File) ([]string, error) {
	_, exists := parts["xl/sharedstrings.xml"]
	if !exists {
		return nil, nil
	}
	var stringTable sharedStringsXML
	err := decodePart(parts, "xl/sharedStrings.xml", &stringTable)
	if err != nil {
		return nil, err
	}
	texts := make([]string, 0, len(stringTable.Items))
	for _, item := range stringTable.Items {
		texts = append(texts, item.String())
	}
	return texts, nil
}

func readWorksheet(parts map[string]*zip.File, path string, shared []string) ([][]string, error) {
	var worksheet worksheetXML
	err := decodePart(parts, path, &worksheet)
	if err != nil {
		return nil, err
	}
	rows := make([][]string, 0, len(worksheet.Rows))
	for _, xmlRow := range worksheet.Rows {
		row := []string{}
		for _, cell := range xmlRow.Cells {
			column := columnIndex(cell.Reference)
			for len(row) <= column {
				row = append(row, "")
			}
			row[column] = cellText(cell.Type, cell.Value, cell.Inline, shared)
		}
		rows = append(rows, row)
	}
	return rows, nil
}

func cellText(cellType, value string, inline richTextXML, shared []string) string {
	switch cellType {
	case "s":
		index, err := strconv.Atoi(strings.TrimSpace(value))
		if err != nil || index < 0 || index >= len(shared) {
			return ""
		}
		return strings.TrimSpace(shared[index])
	case "inlineStr":
		return strings.TrimSpace(inline.String())
	default:
		return strings.TrimSpace(value)
	}
}

// columnIndex turns a cell reference such as "C7" into the zero-based column,
// 2. A reference without letters counts as column 0.
func columnIndex(reference string) int {
	column := 0
	for _, character := range reference {
		if character < 'A' || character > 'Z' {
			break
		}
		column = column*26 + int(character-'A') + 1
	}
	return max(column-1, 0)
}
