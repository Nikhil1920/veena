package com.byanr.veena.android.ime

import com.byanr.veena.android.data.LANGUAGES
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
}
