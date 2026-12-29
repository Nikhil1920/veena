package com.byanr.veena.android.ime

import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.byanr.veena.android.MainActivity
import com.byanr.veena.android.VeenaApplication
import com.byanr.veena.android.data.PUNCTUATION_CONTEXT
import com.byanr.veena.android.data.backspaceLength
import com.byanr.veena.android.data.replacesSpace
import com.byanr.veena.android.ui.theme.VeenaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The Veena voice keyboard. Hosts the Compose input view by acting as the
 * LifecycleOwner/ViewModelStoreOwner/SavedStateRegistryOwner the ComposeView
 * expects — an InputMethodService owns no Activity, so the view tree owners
 * must be wired by hand.
 *
 * One [ImeSession] is built for the service lifetime; the engine is loaded
 * lazily on the first mic press and unloaded again after an idle timeout.
 * [VeenaVoiceInputService] reuses all of it as the voice input other
 * keyboards' mic keys switch to.
 */
open class VeenaImeService :
    InputMethodService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val imeViewModelStore = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    private lateinit var imeSession: ImeSession

    /** True while the focused field is password-style; the mic must stay off. */
    private val sensitiveField = MutableStateFlow(false)

    /** What the enter key does in the focused field; null for a plain enter. */
    private val enterKeyAction = MutableStateFlow<Int?>(null)

    /** The text of the dictation in progress, as the focused field shows it. */
    private val preview = ComposingPreview()
    private var fieldShowsLiveText = true

    /** The field that has the input. */
    private var field: FieldIdentity? = null

    /**
     * True for the voice input other keyboards switch to from their mic key:
     * it listens as soon as it opens and hands back to that keyboard after
     * inserting the text.
     */
    protected open val isVoiceInput: Boolean = false

    /**
     * Set each time the voice input opens on a field; the panel starts
     * listening and clears it, so a rebuilt panel doesn't start again.
     */
    private val autoStartPending = MutableStateFlow(false)

    override val lifecycle: Lifecycle get() = lifecycleRegistry

    override val viewModelStore: ViewModelStore get() = imeViewModelStore

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        val container = (application as VeenaApplication).container
        imeSession = ImeSession(this, container.engine, container.models, container.prefs)
        ImeSubtypes.sync(this)
        lifecycleScope.launch {
            imeSession.state.map { it.isActive }.distinctUntilChanged().collect { active ->
                if (active) currentInputConnection?.let(preview::remember)
            }
        }
        lifecycleScope.launch {
            imeSession.liveText.collect { text ->
                val connection = currentInputConnection ?: return@collect
                if (text.isEmpty()) {
                    preview.clear(connection)
                } else if (fieldShowsLiveText) {
                    preview.show(connection, text)
                }
            }
        }
    }

    override fun onDestroy() {
        imeSession.shutdown()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        imeViewModelStore.clear()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        // Compose needs the view-tree owners on the ComposeView itself AND on
        // the IME Dialog's decor view: the window recomposer resolves the
        // lifecycle from the decor, and crashes at first attach without it.
        val decor = window?.window?.decorView
        decor?.setViewTreeLifecycleOwner(this)
        decor?.setViewTreeViewModelStoreOwner(this)
        decor?.setViewTreeSavedStateRegistryOwner(this)

        val view = ComposeView(this)
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setContent {
            VeenaTheme {
                val sensitive by sensitiveField.collectAsState()
                val autoStart by autoStartPending.collectAsState()
                val enterAction by enterKeyAction.collectAsState()
                VeenaKeyboardView(
                    imeSession = imeSession,
                    sensitiveField = sensitive,
                    enterAction = enterAction,
                    onBackspace = ::deleteBackward,
                    onPunctuation = ::typePunctuation,
                    onSpace = ::typeSpace,
                    onEnter = ::pressEnter,
                    onSwitchKeyboard = if (isVoiceInput) ::returnToPreviousKeyboard else ::switchToNextKeyboard,
                    onOpenVeena = ::openVeena,
                    onCommit = ::commitDictation,
                    voiceInput = isVoiceInput,
                    autoStart = autoStart,
                    onAutoStarted = { autoStartPending.value = false },
                )
            }
        }
        return view
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        fieldShowsLiveText = showsLiveText(attribute.inputType) && !isSensitiveField(attribute.inputType)
        if (restarting) preview.onInputRestarted()

        val current = FieldIdentity(attribute)
        // Apps restart input several times as a field opens. That runs into a
        // dictation that starts by itself, and isn't the user moving on.
        val settled = SystemClock.uptimeMillis() - imeSession.startedAt > FIELD_SETTLE_MS
        if (settled && imeSession.state.value.isActive &&
            movedToAnotherField(field, current, restarting, currentInputConnection?.let(preview::isIn))
        ) {
            imeSession.abandonDictation()
            preview.onInputFinished()
        }
        field = current
    }

    override fun onFinishInput() {
        // Best effort: a field losing focus may already have stopped listening.
        currentInputConnection?.let(preview::clear)
        preview.onInputFinished()
        super.onFinishInput()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        // Hiding the keyboard cancels the dictation, and the default here
        // finishes composing text: without this the preview would stay in
        // the field as if it had been dictated.
        currentInputConnection?.let(preview::clear)
        super.onFinishInputView(finishingInput)
    }

    override fun onStartInputView(editorInfo: EditorInfo, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        sensitiveField.value = isSensitiveField(editorInfo.inputType)
        // Focus moved to a password in the middle of a dictation.
        if (sensitiveField.value) imeSession.cancelDictation()
        enterKeyAction.value = enterAction(editorInfo.imeOptions)
        if (isVoiceInput && !restarting) autoStartPending.value = true
    }

    override fun onWindowShown() {
        super.onWindowShown()
        imeSession.dismissError()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        autoStartPending.value = false
        imeSession.cancelDictation() // A hidden keyboard must never orphan the mic.
        imeSession.scheduleIdleUnload()
    }

    private fun deleteBackward() {
        preview.editBefore(currentInputConnection ?: return) { connection ->
            if (sensitiveField.value) { // Never read.
                connection.deleteSurroundingTextInCodePoints(1, 0)
            } else if (!connection.getSelectedText(0).isNullOrEmpty()) {
                connection.commitText("", 1)
            } else {
                val before = connection.getTextBeforeCursor(BACKSPACE_CONTEXT, 0)?.toString().orEmpty()
                connection.deleteSurroundingText(backspaceLength(before).coerceAtLeast(1), 0)
            }
        }
    }

    private fun typePunctuation(mark: String) {
        preview.editBefore(currentInputConnection ?: return) { connection ->
            // A password is typed exactly as tapped, and never read. A mark
            // typed over a selection replaces that and nothing around it.
            val movesUp = !sensitiveField.value &&
                connection.getSelectedText(0).isNullOrEmpty() &&
                replacesSpace(
                    mark,
                    connection.getTextBeforeCursor(PUNCTUATION_CONTEXT, 0)?.toString().orEmpty(),
                )
            if (movesUp) {
                connection.deleteSurroundingText(1, 0)
                connection.commitText("$mark ", 1)
            } else {
                connection.commitText(mark, 1)
            }
        }
    }

    private fun typeSpace() {
        preview.editBefore(currentInputConnection ?: return) { it.commitText(" ", 1) }
    }

    /**
     * Off during a dictation: "next" or "send" could move to another field,
     * and the text still to come would land there.
     */
    private fun pressEnter() {
        if (imeSession.state.value.isActive) return
        val connection = currentInputConnection ?: return
        val editorInfo = currentInputEditorInfo ?: return
        val action = enterAction(editorInfo.imeOptions)
        preview.clear(connection) // Left for a moment by a cancelled dictation.
        when {
            action != null -> connection.performEditorAction(action)
            takesNewLines(editorInfo.inputType) -> connection.commitText("\n", 1)
            else -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun commitDictation(text: String) {
        // The transcript of a dictation begun in the field before this one.
        if (sensitiveField.value) return
        val connection = currentInputConnection ?: return
        preview.commit(connection, text.trimEnd() + " ")
        if (isVoiceInput) returnToPreviousKeyboard()
    }

    /** Hands the field back to the keyboard whose mic key opened the voice input. */
    private fun returnToPreviousKeyboard() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (switchToPreviousInputMethod()) return
            if (switchToNextInputMethod(false)) return
        } else {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val token = window?.window?.attributes?.token
            @Suppress("DEPRECATION")
            if (token != null && imm.switchToLastInputMethod(token)) return
        }
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    private fun switchToNextKeyboard() {
        // Service-level switchToNextInputMethod is API 28+; fall back to the
        // InputMethodManager (needs the IME window token) on older devices.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            switchToNextInputMethod(false)
            return
        }
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val token = window?.window?.decorView?.windowToken
        if (token != null && imm.switchToNextInputMethod(token, false)) return
        imm.showInputMethodPicker()
    }

    private fun openVeena() {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_VOICE_KEYBOARD, true)
            // Reuse a running app (it gets the link in onNewIntent).
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        startActivity(intent)
    }

    companion object {
        const val EXTRA_OPEN_VOICE_KEYBOARD = "open_voice_keyboard"

        private const val FIELD_SETTLE_MS = 700L

        /** Longer than any emoji. */
        private const val BACKSPACE_CONTEXT = 40
    }
}
