package com.byanr.veena.android.ime

import android.view.inputmethod.InputConnection

/**
 * A dictation's live text in the focused field. It is kept as the field's
 * composing text, so each update, and finally the transcript, replaces the
 * one before in place.
 */
class ComposingPreview {

    /** The preview the field holds, if any. */
    private var shown: String? = null

    /**
     * The field restarted input and with it dropped the composing state:
     * [shown] now sits before the cursor as ordinary text.
     */
    private var detached = false

    fun show(connection: InputConnection, text: String) {
        if (text == shown && !detached) return
        reclaim(connection)
        connection.setComposingText(text, 1)
        shown = text
    }

    /** Replaces the preview, if there is one, with the final [text]. */
    fun commit(connection: InputConnection, text: String) {
        reclaim(connection)
        connection.commitText(text, 1)
        connection.finishComposingText()
        shown = null
    }

    /** Takes the preview back out of the field. */
    fun clear(connection: InputConnection) {
        if (shown == null) return
        reclaim(connection)
        connection.commitText("", 1)
        shown = null
    }

    /**
     * Makes [edit] to the text before the preview. Editing with the preview
     * in place would replace it, because it is the field's composing text.
     */
    fun editBefore(connection: InputConnection, edit: (InputConnection) -> Unit) {
        val held = shown
        connection.beginBatchEdit()
        try {
            clear(connection)
            edit(connection)
            remember(connection)
            if (held != null) show(connection, held)
        } finally {
            connection.endBatchEdit()
        }
    }

    /** The field's own text at the cursor, to know it by while there is no preview. */
    private var ownText: String? = null

    /** Takes note of the field a dictation starts in, or has typed in. */
    fun remember(connection: InputConnection) {
        ownText = connection.getTextBeforeCursor(SEARCHED, 0)?.toString()
    }

    /**
     * Whether [connection]'s field is the one the dictation was started in,
     * going by the text it should hold: the end of the preview, or without one
     * what was before the cursor. A field that doesn't answer is taken for
     * another. Null when both are empty, which tells nothing.
     */
    fun isIn(connection: InputConnection): Boolean? {
        val expected = shown?.takeLast(SEARCHED) ?: ownText ?: return null
        val before = connection.getTextBeforeCursor(SURROUNDING, 0) ?: return false
        val text = "$before${connection.getTextAfterCursor(SURROUNDING, 0) ?: ""}"
        if (expected.isEmpty()) return if (text.isEmpty()) null else false
        return expected in text
    }

    fun onInputRestarted() {
        if (shown != null) detached = true
    }

    /** The preview stays behind in a field input has moved away from. */
    fun onInputFinished() {
        shown = null
        detached = false
    }

    /**
     * Deletes a detached preview, so what is written next replaces it rather
     * than follows it. If the field has changed the text meanwhile, it is
     * left alone.
     */
    private fun reclaim(connection: InputConnection) {
        if (!detached) return
        detached = false
        val old = shown.orEmpty()
        if (old.isNotEmpty() && connection.getTextBeforeCursor(old.length, 0)?.toString() == old) {
            connection.deleteSurroundingText(old.length, 0)
        }
    }

    private companion object {
        const val SEARCHED = 30
        const val SURROUNDING = 1000
    }
}
