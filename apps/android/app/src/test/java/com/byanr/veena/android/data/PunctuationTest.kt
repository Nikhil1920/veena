package com.byanr.veena.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PunctuationTest {

    private fun marks(code: String) = punctuationFor(code).map { it.mark }

    @Test
    fun scriptsWithTheirOwnSentenceEndersStartWithThem() {
        assertEquals(listOf("।", "॥"), marks("sa").take(2))
        assertEquals(listOf("᱾", "᱿"), marks("sat").take(2))
        assertEquals("꯫", marks("mni").first())
        assertEquals(listOf("۔", "،", "؟"), marks("ur").take(3))
        assertEquals(".", marks("te").first())
    }

    @Test
    fun everyRowFitsAPhoneAndHasNoDuplicates() {
        for (language in LANGUAGES) {
            val marks = marks(language.code)
            assertTrue(language.code, marks.size in 9..10)
            assertEquals(language.code, marks.distinct(), marks)
        }
    }

    @Test
    fun sentenceMarksGoBeforeTheSpaceADictationLeaves() {
        for (mark in listOf(".", ",", "?", ")", "।", "॥", "᱾", "꯫", "۔", "؟")) {
            assertTrue(mark, replacesSpace(mark, "शब्द "))
        }
    }

    @Test
    fun otherMarksAndPlacesKeepTheSpace() {
        assertFalse(replacesSpace("(", "word "))
        assertFalse(replacesSpace("-", "word "))
        assertFalse(replacesSpace(".", "word"))
        assertFalse(replacesSpace(".", "word  "))
        assertFalse(replacesSpace(".", "word\n "))
        assertFalse(replacesSpace(".", " "))
        assertFalse(replacesSpace(".", ""))
    }

    @Test
    fun aQuotationMarkClosesOnlyAnOpenQuotation() {
        assertFalse(replacesSpace("\"", "he said "))
        assertTrue(replacesSpace("\"", "he said \"hello "))
        assertFalse(replacesSpace("\"", "\"hello\" and "))
        assertFalse(replacesSpace("\"", "an \"odd line\nnext "))
    }

    @Test
    fun dictationsAreSpacedApartExceptWhereALineOrPhraseOpens() {
        assertTrue(needsSpaceAfter("word"))
        assertTrue(needsSpaceAfter("word।"))
        assertTrue(needsSpaceAfter("\"word\""))
        for (text in listOf("", "word ", "word\n", "word (", "word \"")) {
            assertFalse(text, needsSpaceAfter(text))
        }
    }

    @Test
    fun marksAreTypedAtTheCursorOrOverTheSelection() {
        assertEquals("word।" to 5, typeMark("word", 4, 4, "।"))
        assertEquals("word। " to 6, typeMark("word ", 5, 5, "।"))
        assertEquals("one, two" to 5, typeMark("one two", 4, 4, ","))
        assertEquals("one ," to 5, typeMark("one two", 4, 7, ","))
        assertEquals("one\n two" to 4, typeMark("one two", 3, 3, "\n"))
    }

    @Test
    fun backspaceTakesTheSelectionOrTheCharacterBeforeTheCursor() {
        assertEquals("wor" to 3, deleteBackward("word", 4, 4))
        assertEquals("ne two" to 0, deleteBackward("one two", 1, 1))
        assertEquals("one " to 4, deleteBackward("one two", 4, 7))
        assertEquals("word" to 0, deleteBackward("word", 0, 0))
    }

    @Test
    fun backspaceTakesAnEmojiAsAWhole() {
        val grin = "\uD83D\uDE00"
        val thumbWithSkinTone = "\uD83D\uDC4D\uD83C\uDFFD"
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        val heart = "\u2764\uFE0F"
        val flag = "\uD83C\uDDEE\uD83C\uDDF3"
        for (emoji in listOf(grin, thumbWithSkinTone, family, heart, flag)) {
            assertEquals("a" to 1, deleteBackward("a$emoji", 1 + emoji.length, 1 + emoji.length))
        }
    }

    @Test
    fun backspaceTakesIndicTextSignBySign() {
        // The vowel sign goes and its consonant stays.
        assertEquals("కి".dropLast(1) to 1, deleteBackward("కి", 2, 2))
        assertEquals("क्" to 2, deleteBackward("क्ष", 3, 3))
        assertEquals("शब्द" to 4, deleteBackward("शब्द।", 5, 5))
    }
}
