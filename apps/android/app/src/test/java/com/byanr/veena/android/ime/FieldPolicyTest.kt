package com.byanr.veena.android.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldPolicyTest {

    @Test
    fun textPasswordIsSensitive() {
        assertTrue(
            isSensitiveField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            )
        )
    }

    @Test
    fun visiblePasswordIsSensitive() {
        assertTrue(
            isSensitiveField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )
        )
    }

    @Test
    fun webPasswordIsSensitive() {
        assertTrue(
            isSensitiveField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
        )
    }

    @Test
    fun numberPasswordIsSensitive() {
        assertTrue(
            isSensitiveField(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            )
        )
    }

    @Test
    fun plainTextIsNotSensitive() {
        assertFalse(
            isSensitiveField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL
            )
        )
    }

    @Test
    fun emailFieldIsNotSensitive() {
        assertFalse(
            isSensitiveField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            )
        )
    }

    @Test
    fun multiLineFieldIsNotSensitive() {
        assertFalse(
            isSensitiveField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE
            )
        )
    }

    @Test
    fun plainNumberFieldIsNotSensitive() {
        assertFalse(
            isSensitiveField(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_NORMAL
            )
        )
    }

    @Test
    fun phoneFieldIsNotSensitive() {
        assertFalse(isSensitiveField(InputType.TYPE_CLASS_PHONE))
    }

    @Test
    fun keyEventOnlyFieldsShowNoLiveText() {
        assertFalse(showsLiveText(InputType.TYPE_NULL))
        assertTrue(showsLiveText(InputType.TYPE_CLASS_TEXT))
        assertTrue(showsLiveText(InputType.TYPE_CLASS_NUMBER))
    }

    @Test
    fun enterFollowsTheFieldsAction() {
        assertEquals(EditorInfo.IME_ACTION_SEARCH, enterAction(EditorInfo.IME_ACTION_SEARCH))
        assertEquals(
            EditorInfo.IME_ACTION_SEND,
            enterAction(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI),
        )
        assertNull(enterAction(EditorInfo.IME_ACTION_UNSPECIFIED))
        assertNull(enterAction(EditorInfo.IME_ACTION_NONE))
    }

    @Test
    fun chatFieldsThatOptOutOfTheActionGetAPlainEnter() {
        assertNull(enterAction(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
    }

    @Test
    fun onlyMultiLineTextTakesNewLines() {
        assertTrue(takesNewLines(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        assertFalse(takesNewLines(InputType.TYPE_CLASS_TEXT))
        assertFalse(takesNewLines(InputType.TYPE_NULL))
    }

    @Test
    fun multiLineForFullscreenKeyboardsOnlyIsASingleLineField() {
        assertFalse(
            takesNewLines(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE)
        )
    }

    private val body = FieldIdentity("mail", 7, null, InputType.TYPE_CLASS_TEXT, "Body")

    @Test
    fun aFieldThatRestartsInputIsStillTheSame() {
        assertFalse(movedToAnotherField(body, body.copy(), restarting = true, textFound = null))
        assertFalse(movedToAnotherField(body, body.copy(), restarting = true, textFound = true))
        assertFalse(movedToAnotherField(null, body, restarting = false, textFound = null))
    }

    @Test
    fun anotherFieldIsNoticedEvenWhenReportedAsARestart() {
        assertTrue(movedToAnotherField(body, body.copy(), restarting = false, textFound = null))
        assertTrue(movedToAnotherField(body, body.copy(hint = "Subject"), restarting = true, textFound = null))
        assertTrue(movedToAnotherField(body, body.copy(), restarting = true, textFound = false))
    }

    @Test
    fun urlFieldIsNotSensitive() {
        // TYPE_TEXT_VARIATION_URI shares its bits with TYPE_NUMBER_VARIATION_PASSWORD.
        assertFalse(
            isSensitiveField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            )
        )
    }
}
