package dev.letsmoe.drift.ui.screens.search

import dev.letsmoe.drift.core.model.LyricMatch

/** Shorter queries are a title or a name far more often than a remembered line. */
private const val MINIMUM_LYRIC_WORDS = 5

/** A word of a query or snippet: where it sits in the text and its lower-cased form without quotes. */
private data class TextWord(val start: Int, val end: Int, val normalized: String)

/** A stretch of a snippet to draw as matched; [end] is exclusive. */
data class HighlightRange(val start: Int, val end: Int)

/**
 * Whether [query] reads like a line of lyrics: five or more words, none of which is the name of an
 * artist found for it. A line that merely holds an artist's name ("daft punk around the world
 * live") is most likely a normal search. [artistNames] are the artists the normal search returned.
 */
fun looksLikeLyricLine(query: String, artistNames: List<String> = emptyList()): Boolean {
    val queryWords = wordsOf(query).map { word -> word.normalized }
    if (queryWords.size < MINIMUM_LYRIC_WORDS) {
        return false
    }
    return artistNames.none { name -> containsWholeWords(queryWords, name) }
}

private fun containsWholeWords(queryWords: List<String>, name: String): Boolean {
    val nameWords = wordsOf(name).map { word -> word.normalized }
    if (nameWords.isEmpty() || nameWords.size > queryWords.size) {
        return false
    }
    for (start in 0..queryWords.size - nameWords.size) {
        if (queryWords.subList(start, start + nameWords.size) == nameWords) {
            return true
        }
    }
    return false
}

/**
 * The parts of [snippet] to highlight: every word that is one of the words of [query]. Words
 * separated by nothing but spaces (and a word's closing quote) become one range, so a matched phrase is one highlight.
 */
fun highlightRanges(snippet: String, query: String): List<HighlightRange> {
    val queryWords = wordsOf(query).map { word -> word.normalized }.toSet()
    if (queryWords.isEmpty()) {
        return emptyList()
    }
    val ranges = mutableListOf<HighlightRange>()
    var previousEnd = -1
    for (word in wordsOf(snippet)) {
        if (word.normalized !in queryWords) {
            previousEnd = -1
            continue
        }
        val last = ranges.lastOrNull()
        if (last != null && previousEnd == last.end && isSpaceOrQuote(snippet, previousEnd, word.start)) {
            ranges[ranges.lastIndex] = HighlightRange(last.start, word.end)
        } else {
            ranges.add(HighlightRange(word.start, word.end))
        }
        previousEnd = word.end
    }
    return ranges
}

/** A gap of spaces and the quote that ends a word like "lovin'" does not break a phrase. */
private fun isSpaceOrQuote(text: String, start: Int, end: Int): Boolean {
    for (index in start until end) {
        if (text[index] != ' ' && !isApostrophe(text[index])) {
            return false
        }
    }
    return true
}

/** Words as the core reads them: letters and digits, case ignored, apostrophes inside a word dropped. */
private fun wordsOf(text: String): List<TextWord> {
    val words = mutableListOf<TextWord>()
    val normalized = StringBuilder()
    var start = -1
    for (index in text.indices) {
        val character = text[index]
        if (character.isLetterOrDigit()) {
            if (start < 0) {
                start = index
            }
            normalized.append(character.lowercaseChar())
            continue
        }
        if (start >= 0 && isApostrophe(character)) {
            continue
        }
        if (start >= 0) {
            words.add(TextWord(start, endOfWord(text, index), normalized.toString()))
            normalized.clear()
            start = -1
        }
    }
    if (start >= 0) {
        words.add(TextWord(start, endOfWord(text, text.length), normalized.toString()))
    }
    return words
}

/** A trailing apostrophe is not part of the word: "lovin'" highlights "lovin". */
private fun endOfWord(text: String, scannedUntil: Int): Int {
    var end = scannedUntil
    while (end > 0 && isApostrophe(text[end - 1])) {
        end--
    }
    return end
}

private fun isApostrophe(character: Char): Boolean = character == '\'' || character == '’' || character == '`'

/** The matches whose lyrics hold the line, which the core puts first. */
fun List<LyricMatch>.withSnippets(): List<LyricMatch> = filter { match -> match.hasSnippet }

/** The songs only YouTube Music guessed. */
fun List<LyricMatch>.withoutSnippets(): List<LyricMatch> = filterNot { match -> match.hasSnippet }
