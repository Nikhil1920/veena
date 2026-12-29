package com.byanr.veena.android.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * True when [inputType] (an `EditorInfo.inputType` value) is a password-style
 * field: text, visible-text, web or number password. The keyboard disables
 * the mic for these — dictation must never see their contents.
 *
 * Variations only mean something within their class: the number-password
 * bits equal the text URI bits, so a URL field must not read as a password.
 */
fun isSensitiveField(inputType: Int): Boolean {
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    return when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT ->
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else -> false
    }
}

/**
 * False for a field that takes key events only (`TYPE_NULL`: terminals,
 * games). It has no composing text to revise, so live text stays out of it
 * and only the finished transcript is typed.
 */
fun showsLiveText(inputType: Int): Boolean = inputType != InputType.TYPE_NULL

/** What tells one text field from another, as far as a keyboard is told. */
data class FieldIdentity(
    val packageName: String?,
    val fieldId: Int,
    val fieldName: String?,
    val inputType: Int,
    val hint: String?,
) {
    constructor(info: EditorInfo) : this(
        info.packageName, info.fieldId, info.fieldName, info.inputType, info.hintText?.toString(),
    )
}

/**
 * Whether input that starts in [current] has left [previous]. A field may
 * restart input on its own, but web pages and Compose screens also report
 * moving to another field as a restart, so [restarting] alone doesn't settle
 * it. [textFound] does: whether this field has the text the previous one had
 * (see [ComposingPreview.isIn]), or null when that can't be told.
 */
fun movedToAnotherField(
    previous: FieldIdentity?,
    current: FieldIdentity,
    restarting: Boolean,
    textFound: Boolean?,
): Boolean = when {
    previous == null -> false
    !restarting || previous != current -> true
    else -> textFound == false
}

/**
 * The action the enter key performs (an `EditorInfo.IME_ACTION_*` value),
 * going by the field's `imeOptions`; null when it is a plain enter key.
 */
fun enterAction(imeOptions: Int): Int? {
    if (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
    return when (val action = imeOptions and EditorInfo.IME_MASK_ACTION) {
        EditorInfo.IME_ACTION_UNSPECIFIED, EditorInfo.IME_ACTION_NONE -> null
        else -> action
    }
}

/**
 * True when a plain enter key adds a line; other fields get the key press.
 * `TYPE_TEXT_FLAG_IME_MULTI_LINE` doesn't count: it marks a single-line field
 * that only a fullscreen keyboard may show as several lines, and Veena never
 * goes fullscreen.
 */
fun takesNewLines(inputType: Int): Boolean =
    inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
        inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
