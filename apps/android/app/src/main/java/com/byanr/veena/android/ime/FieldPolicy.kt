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
