package com.byanr.veena.android.data

import java.text.BreakIterator

/** A key of the punctuation row: the [mark] it types and its spoken [name]. */
data class PunctuationKey(val mark: String, val name: String)

// Mirrors veena-ios's Shared/Punctuation.swift: same marks, same order.

private val FULL_STOP = PunctuationKey(".", "Full stop")
private val COMMA = PunctuationKey(",", "Comma")
private val QUESTION = PunctuationKey("?", "Question mark")
private val EXCLAMATION = PunctuationKey("!", "Exclamation mark")
private val HYPHEN = PunctuationKey("-", "Hyphen")
private val COLON = PunctuationKey(":", "Colon")
private val SEMICOLON = PunctuationKey(";", "Semicolon")
private val QUOTE = PunctuationKey("\"", "Quotation mark")
private val OPEN_BRACKET = PunctuationKey("(", "Open bracket")
private val CLOSE_BRACKET = PunctuationKey(")", "Close bracket")

private val COMMON = listOf(
    FULL_STOP, COMMA, QUESTION, EXCLAMATION, HYPHEN,
    COLON, SEMICOLON, QUOTE, OPEN_BRACKET, CLOSE_BRACKET,
)

/** For scripts with their own sentence enders, which take the first keys. */
private fun withEnders(vararg enders: PunctuationKey) =
    enders.toList() +
        listOf(COMMA, QUESTION, EXCLAMATION, FULL_STOP, HYPHEN, COLON, SEMICOLON, QUOTE)

private val DANDA = withEnders(
    PunctuationKey("।", "Purna viram"),
    PunctuationKey("॥", "Double danda"),
)

private val OL_CHIKI = withEnders(
    PunctuationKey("᱾", "Mucaad"),
    PunctuationKey("᱿", "Double mucaad"),
)

private val MEETEI = withEnders(PunctuationKey("꯫", "Cheikhei"))

private val PERSO_ARABIC = listOf(
    PunctuationKey("۔", "Full stop"),
    PunctuationKey("،", "Comma"),
    PunctuationKey("؟", "Question mark"),
    EXCLAMATION, HYPHEN, COLON,
    PunctuationKey("؛", "Semicolon"),
    QUOTE, OPEN_BRACKET, CLOSE_BRACKET,
)

/**
 * The punctuation row for a dictation language, in the script its model
 * writes: Sindhi comes out in Devanagari, Manipuri in Meetei Mayek. At most
 * ten keys, so the row fits a phone without scrolling.
 */
fun punctuationFor(languageCode: String): List<PunctuationKey> = when (languageCode) {
    "as", "bn", "brx", "doi", "hi", "mai", "ne", "or", "pa", "sa", "sd" -> DANDA
    "sat" -> OL_CHIKI
    "mni" -> MEETEI
    "ks", "ur" -> PERSO_ARABIC
    else -> COMMON
}

/** Marks written straight after a word, with the space following them. */
private const val CLOSING_MARKS = ".,?!:;)।॥᱾᱿꯫۔،؟؛"

/** How much text before the cursor [replacesSpace] should be given. */
const val PUNCTUATION_CONTEXT = 200

/**
 * True when [mark] belongs before the space [textBefore] ends in rather than
 * after it. Every dictation ends in a space, so without this a full stop
 * would come out as "word ." instead of "word. ".
 */
fun replacesSpace(mark: String, textBefore: String): Boolean {
    if (!textBefore.endsWith(' ')) return false
    val previous = textBefore.dropLast(1).lastOrNull() ?: return false
    if (previous.isWhitespace()) return false
    // The same key opens and closes a quotation; it closes one that is open.
    if (mark == "\"") return hasOpenQuotation(textBefore)
    return mark in CLOSING_MARKS
}

/**
 * True when dictated text needs a space between it and [textBefore]: not
 * after a space or a new line, nor just inside a bracket or quotation.
 */
fun needsSpaceAfter(textBefore: String): Boolean {
    val last = textBefore.lastOrNull() ?: return false
    if (last.isWhitespace() || last == '(') return false
    return last != '"' || !hasOpenQuotation(textBefore)
}

private fun hasOpenQuotation(text: String): Boolean =
    text.substringAfterLast('\n').count { it == '"' } % 2 == 1

/**
 * How many UTF-16 units a backspace after [textBefore] removes. An emoji goes
 * as a whole, however many code points it takes; a written syllable goes sign
 * by sign, as with any keyboard, so a wrong vowel sign can be put right.
 */
fun backspaceLength(textBefore: String): Int {
    if (textBefore.isEmpty()) return 0
    val end = textBefore.length
    val characters = BreakIterator.getCharacterInstance().apply { setText(textBefore) }
    val start = characters.preceding(end).coerceAtLeast(0)
    return if (Character.isLetter(textBefore.codePointAt(start))) {
        end - textBefore.offsetByCodePoints(end, -1)
    } else {
        end - start
    }
}

/** [text] after a backspace, and where the cursor goes; see [typeMark]. */
fun deleteBackward(text: String, start: Int, end: Int): Pair<String, Int> {
    val from = when {
        start != end -> start
        else -> start - backspaceLength(text.substring(0, start))
    }
    return text.removeRange(from, end) to from
}

/**
 * [text] after [mark] (or a space or new line) is typed over the selection from
 * [start] to [end], and where the cursor goes.
 */
fun typeMark(text: String, start: Int, end: Int, mark: String): Pair<String, Int> {
    val before = text.substring(0, start)
    val typed = if (start == end && replacesSpace(mark, before)) {
        before.dropLast(1) + mark + " "
    } else {
        before + mark
    }
    return typed + text.substring(end) to typed.length
}
