package com.byanr.veena.android.ui.dictate

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.byanr.veena.android.AppViewModel
import com.byanr.veena.android.R
import com.byanr.veena.android.data.MicMode
import com.byanr.veena.android.data.deleteBackward
import com.byanr.veena.android.data.languageByCode
import com.byanr.veena.android.data.needsSpaceAfter
import com.byanr.veena.android.data.punctuationFor
import com.byanr.veena.android.data.typeMark
import com.byanr.veena.android.engine.EngineState
import com.byanr.veena.android.ui.FlatKey
import com.byanr.veena.android.ui.PunctuationKeys
import com.byanr.veena.android.ui.copyText
import com.byanr.veena.android.ui.rememberUsesVeenaKeyboard
import com.byanr.veena.android.ui.requestPlayReview
import com.byanr.veena.android.ui.settings.isVoiceKeyboardReady
import com.byanr.veena.android.ui.shareVeena
import com.byanr.veena.android.ui.theme.AccentBlue
import com.byanr.veena.android.ui.theme.StatusInitializing
import com.byanr.veena.android.ui.theme.StatusReady
import com.byanr.veena.android.ui.theme.StatusRecording
import com.byanr.veena.android.ui.theme.veenaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DictateScreen(
    appViewModel: AppViewModel,
    onOpenLanguagePicker: () -> Unit,
    onOpenVoiceKeyboard: () -> Unit,
    viewModel: DictateViewModel = viewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = veenaColors

    val engineState by viewModel.engineState.collectAsState()
    val isRecording by viewModel.isRecording.collectAsState()
    val isTranscribing by viewModel.isTranscribing.collectAsState()
    val transcribeProgress by viewModel.transcribeProgress.collectAsState()
    val isCancelling by viewModel.isCancelling.collectAsState()
    val text by viewModel.text.collectAsState()
    val textRevision by viewModel.textRevision.collectAsState()
    val liveText by viewModel.liveText.collectAsState()
    val lastRecording by viewModel.lastRecording.collectAsState()
    val error by viewModel.error.collectAsState()
    val playingPath by viewModel.player.playingPath.collectAsState()
    val settings by appViewModel.settings.collectAsState()
    // Once Veena is used regularly, a finished dictation brings up Google
    // Play's rating sheet a moment after its text lands, unless the next
    // recording has already started.
    val activity = LocalActivity.current
    LaunchedEffect(viewModel, activity) {
        if (activity == null) return@LaunchedEffect
        viewModel.reviewDue.collect {
            delay(REVIEW_PROMPT_DELAY_MS)
            if (!viewModel.isRecording.value && !viewModel.isTranscribing.value) {
                viewModel.onReviewRequested()
                activity.requestPlayReview()
            }
        }
    }
    val micMode = settings?.micMode ?: MicMode.HOLD
    // Read inside gesture callbacks so they always see the latest value without
    // restarting the pointerInput handler mid-press.
    val currentMicMode by rememberUpdatedState(micMode)

    val snackbar = remember { SnackbarHostState() }

    // Bumped on every resume so the keyboard banner notices the keyboard
    // being enabled or the mic granted in system settings.
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Elapsed recording time, shown in the status badge while recording.
    var elapsedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isRecording) {
        if (isRecording) {
            val startedAt = System.currentTimeMillis()
            while (true) {
                elapsedMs = System.currentTimeMillis() - startedAt
                delay(200)
            }
        } else {
            elapsedMs = 0L
        }
    }

    // Gentle alpha pulse for recording indicators (status dot + mic ring).
    val pulseAlpha by rememberInfiniteTransition(label = "recordingPulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            tween(durationMillis = 650, easing = LinearEasing),
            RepeatMode.Reverse,
        ),
        label = "recordingPulseAlpha",
    )

    // The field's text with its cursor. Typing changes it together with the
    // view model's text; when the app changes the text (a transcript arrives,
    // Clear), the cursor moves to the end of it.
    var fieldValue by remember {
        val current = viewModel.text.value
        mutableStateOf(TextFieldValue(current, TextRange(current.length)))
    }
    LaunchedEffect(viewModel) {
        viewModel.text.collect { latest ->
            if (latest != fieldValue.text) {
                fieldValue = TextFieldValue(latest, TextRange(latest.length))
            }
        }
    }

    val textScrollState = rememberScrollState()
    // Follow new dictation output: when the app appends a transcript, scroll so
    // the latest text stays visible. Manual edits don't move the view.
    LaunchedEffect(textRevision) {
        if (textRevision > 0) {
            withFrameNanos { }
            textScrollState.animateScrollTo(textScrollState.maxValue)
        }
    }

    // The text of a recording in progress grows at the end: keep it in view.
    LaunchedEffect(liveText) {
        if (liveText.isNotEmpty()) {
            withFrameNanos { }
            textScrollState.scrollTo(textScrollState.maxValue)
        }
    }

    // Same rule as the field: no edits under live text (see onValueChange).
    val canType = !isRecording && liveText.isEmpty()

    /** A key's [change] to the text, given the selection's start and end. */
    fun edit(change: (text: String, start: Int, end: Int) -> Pair<String, Int>) {
        if (viewModel.liveText.value.isNotEmpty() || viewModel.text.value != fieldValue.text) return
        val selection = fieldValue.selection
        val (changed, cursor) = change(fieldValue.text, selection.min, selection.max)
        fieldValue = TextFieldValue(changed, TextRange(cursor))
        viewModel.setText(changed)
        if (cursor == changed.length) {
            scope.launch {
                withFrameNanos { }
                textScrollState.scrollTo(textScrollState.maxValue)
            }
        }
    }

    /** Types a punctuation mark, a space or a new line at the cursor. */
    fun type(mark: String) = edit { text, start, end -> typeMark(text, start, end, mark) }

    fun stopAndTranscribe() {
        scope.launch { viewModel.stopRecordingAndTranscribe() }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            // In HOLD mode the finger that triggered the prompt is long gone, so
            // auto-starting would record with nothing to stop it — only TAP auto-starts.
            if (currentMicMode == MicMode.TAP) {
                scope.launch {
                    try {
                        viewModel.startRecording()
                    } catch (t: Throwable) {
                        viewModel.error.value = t.message ?: "Failed to start recording"
                    }
                }
            }
        } else {
            viewModel.error.value = "Microphone permission is required for dictation"
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(viewModel::transcribeImportedFile)
    }

    LaunchedEffect(error) {
        error?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissError()
        }
    }

    fun beginRecording() {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            scope.launch {
                try {
                    viewModel.startRecording()
                } catch (t: Throwable) {
                    viewModel.error.value = t.message ?: "Failed to start recording"
                }
            }
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val keyboardOpen = WindowInsets.isImeVisible
    val usesVeenaKeyboard = rememberUsesVeenaKeyboard()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A short screen keeps its height for the text. Same limits as iOS.
        val showsPunctuation = maxHeight >= 380.dp
        val showsSpaceRow = maxHeight >= 620.dp
        // The keyboard has taken so much of the screen that everything but the
        // text and its keys makes way.
        val editingCramped = keyboardOpen && maxHeight < 560.dp
        // Veena's keyboard has the same keys. The mic stays for a recording or
        // transcription under way, which it stops.
        val showsKeyPanel =
            !(editingCramped && usesVeenaKeyboard) || isRecording || isTranscribing
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .padding(horizontal = 24.dp),
        ) {
            val (dotColor, statusLabel) = when {
                isRecording -> StatusRecording to "Recording · ${formatDuration(elapsedMs)}"
                isCancelling -> StatusInitializing to "Cancelling..."
                isTranscribing -> StatusInitializing to (
                    transcribeProgress?.let { "Transcribing... ${(it * 100).toInt()}%" }
                        ?: "Transcribing..."
                )
                engineState is EngineState.Ready -> StatusReady to "Ready"
                engineState is EngineState.Error -> StatusRecording to "Model failed to load"
                else -> StatusInitializing to "Loading model..."
            }
            val language = settings?.languageCode?.let(::languageByCode)
            HomeHeader(
                language = language,
                status = HeaderStatus(
                    dotColor = dotColor,
                    label = statusLabel,
                    pulsing = isRecording,
                    progress = transcribeProgress,
                    transcribing = isTranscribing,
                ),
                pulseAlpha = pulseAlpha,
                onOpenLanguagePicker = onOpenLanguagePicker,
                onShare = { context.shareVeena(language) },
            )

            // Until the voice keyboard is set up (or the card is dismissed),
            // point people at the tour.
            val keyboardReady = remember(settings, resumeTick) {
                isVoiceKeyboardReady(context, appViewModel)
            }
            if (settings?.keyboardBannerDismissed == false && !keyboardReady && !editingCramped) {
                VoiceKeyboardBanner(
                    onSetUp = onOpenVoiceKeyboard,
                    onDismiss = appViewModel::dismissKeyboardBanner,
                )
                Spacer(Modifier.height(12.dp))
            }

            Surface(
                color = colors.backgroundElement,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                Column(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .weight(1f)
                        .verticalScroll(textScrollState)
                ) {
                        BasicTextField(
                            value = fieldValue,
                            onValueChange = { value ->
                                // Until the app's own change (a transcript,
                                // Clear) reaches the field, what the field
                                // sends is based on the old text: drop it.
                                val current = viewModel.text.value == fieldValue.text
                                // The transcript replaces the live text when it
                                // arrives; edits in between would be lost under
                                // it, so only cursor moves go through. readOnly
                                // would do it too, but turning it off brings the
                                // keyboard back up.
                                val editable = value.text == fieldValue.text ||
                                    viewModel.liveText.value.isEmpty()
                                if (current && editable) {
                                    fieldValue = value
                                    viewModel.setText(value.text)
                                }
                            },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = colors.text,
                                lineHeight = 24.sp,
                            ),
                            cursorBrush = SolidColor(AccentBlue),
                            visualTransformation = if (liveText.isEmpty()) {
                                VisualTransformation.None
                            } else {
                                LiveTextSuffix(liveText, colors.textSecondary)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            decorationBox = { inner ->
                                if (text.isEmpty() && liveText.isEmpty()) {
                                    Text(
                                        "Transcribed text will appear here...",
                                        color = Color(0xFF999999),
                                    )
                                }
                                inner()
                            },
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(
                            onClick = { context.copyText(text) },
                            enabled = text.isNotEmpty(),
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.textSecondary),
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Copy")
                        }
                        TextButton(
                            onClick = viewModel::clearText,
                            enabled = text.isNotEmpty(),
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.textSecondary),
                        ) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Clear")
                        }
                    }
                }
            }

            // While it plays, its pause button stays.
            lastRecording?.takeIf {
                !editingCramped || playingPath == it.file.absolutePath
            }?.let { recording ->
                if (recording.file.exists()) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        color = AccentBlue,
                        shape = CircleShape,
                        onClick = { viewModel.player.toggle(recording.file.absolutePath) },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        ) {
                            val playing = playingPath == recording.file.absolutePath
                            Icon(
                                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (playing) {
                                    "Pause Audio"
                                } else {
                                    "Play Last Recording · ${formatDuration(recording.durationMs)}"
                                },
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Laid out like the voice keyboard (VeenaKeyboardView): the hint,
            // the mic between two round keys, punctuation, then space and
            // enter. Mirrors veena-ios's DictateView.
            if (showsKeyPanel) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                ) {
                    if (!editingCramped) {
                        Text(
                            text = when {
                                isCancelling -> "Stopping..."
                                isTranscribing -> "Tap × to cancel"
                                micMode == MicMode.HOLD && isRecording -> "Release to transcribe"
                                micMode == MicMode.HOLD -> "Hold to record, release to transcribe"
                                isRecording -> "Tap again to stop"
                                else -> "Tap to record & transcribe"
                            },
                            fontSize = 13.sp,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        // Doubles as the cancel button while a transcription runs.
                        Surface(
                            onClick = {
                                if (isTranscribing) {
                                    viewModel.cancelTranscription()
                                } else {
                                    importLauncher.launch(arrayOf("audio/*"))
                                }
                            },
                            enabled = !isCancelling,
                            shape = CircleShape,
                            color = colors.backgroundElement,
                            modifier = Modifier
                                .size(56.dp)
                                .alpha(if (isCancelling) 0.5f else 1f),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    if (isTranscribing) Icons.Filled.Close else Icons.Outlined.FolderOpen,
                                    contentDescription = if (isTranscribing) {
                                        "Cancel transcription"
                                    } else {
                                        "Import recording"
                                    },
                                    tint = colors.textSecondary,
                                )
                            }
                        }

                        val micEnabled =
                            engineState is EngineState.Ready && !isTranscribing && !isRecording
                        // Key on the mode only: keying on state that flips when recording
                        // starts would tear this handler down mid-press.
                        val micModifier = if (micMode == MicMode.HOLD) {
                            Modifier.pointerInput(micMode) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    if (
                                        engineState !is EngineState.Ready ||
                                        viewModel.isTranscribing.value ||
                                        currentMicMode != MicMode.HOLD
                                    ) {
                                        return@awaitEachGesture
                                    }
                                    beginRecording()
                                    // Hold until the finger actually lifts. Deliberately
                                    // ignore event consumption by the Surface's own click
                                    // handling — only a real release ends the hold.
                                    while (currentEvent.changes.any { it.pressed }) {
                                        awaitPointerEvent()
                                    }
                                    stopAndTranscribe()
                                }
                            }
                        } else {
                            Modifier
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            // Pulsing halo behind the mic while recording. It is
                            // only drawn, outside the mic's bounds: laid out, it
                            // would grow this row and push the screen up.
                            modifier = Modifier.drawBehind {
                                if (isRecording) {
                                    drawCircle(
                                        color = StatusRecording,
                                        radius = 47.dp.toPx(),
                                        alpha = pulseAlpha * 0.35f,
                                    )
                                }
                            },
                        ) {
                            Surface(
                                onClick = {
                                    if (micMode == MicMode.TAP) {
                                        if (isRecording) {
                                            stopAndTranscribe()
                                        } else if (micEnabled) {
                                            beginRecording()
                                        }
                                    }
                                },
                                shape = CircleShape,
                                color = when {
                                    isRecording -> StatusRecording
                                    engineState is EngineState.Ready -> AccentBlue
                                    else -> colors.backgroundSelected
                                },
                                modifier = micModifier
                                    .size(72.dp)
                                    .alpha(if (micEnabled || isRecording) 1f else 0.5f),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    val fraction = transcribeProgress
                                    if (isTranscribing && fraction != null) {
                                        CircularProgressIndicator(
                                            progress = { fraction },
                                            color = Color.White,
                                            trackColor = Color.White.copy(alpha = 0.3f),
                                            strokeWidth = 3.dp,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    } else if (isTranscribing) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 3.dp,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    } else {
                                        Icon(
                                            Icons.Filled.Mic,
                                            contentDescription = "Microphone",
                                            tint = Color.White,
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            onClick = { edit(::deleteBackward) },
                            enabled = canType && text.isNotEmpty(),
                            shape = CircleShape,
                            color = colors.backgroundElement,
                            modifier = Modifier
                                .size(56.dp)
                                .alpha(if (canType && text.isNotEmpty()) 1f else 0.5f),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Backspace,
                                    contentDescription = stringResource(R.string.ime_backspace),
                                    tint = colors.textSecondary,
                                )
                            }
                        }
                    }

                    if (showsPunctuation) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp),
                        ) {
                            PunctuationKeys(
                                keys = punctuationFor(settings?.languageCode.orEmpty()),
                                onPunctuation = ::type,
                                enabled = canType,
                            )
                        }
                    }
                    if (showsSpaceRow) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp),
                        ) {
                            val space = stringResource(R.string.ime_space)
                            FlatKey(
                                contentDescription = space,
                                onClick = { type(" ") },
                                modifier = Modifier.weight(1f),
                                enabled = canType && text.isNotEmpty(),
                            ) {
                                Text(space, fontSize = 15.sp, color = colors.text)
                            }
                            FlatKey(
                                contentDescription = stringResource(R.string.ime_new_line),
                                onClick = { type("\n") },
                                modifier = Modifier.width(92.dp),
                                enabled = canType && text.isNotEmpty(),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardReturn,
                                    contentDescription = null,
                                    tint = colors.text,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/**
 * Shows [live], the text of a recording in progress, after the field's own
 * text, in [color]: dimmer than the rest, because it can still change.
 */
private data class LiveTextSuffix(val live: String, val color: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val shown = buildAnnotatedString {
            append(text)
            withStyle(SpanStyle(color = color)) {
                append(if (text.isBlank() || !needsSpaceAfter(text.text)) live else " $live")
            }
        }
        val ownLength = text.length
        return TransformedText(
            shown,
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int) = offset
                override fun transformedToOriginal(offset: Int) = offset.coerceAtMost(ownLength)
            },
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

/** "Dictate in any app": the way into the voice-keyboard tour from the home screen. */
@Composable
private fun VoiceKeyboardBanner(onSetUp: () -> Unit, onDismiss: () -> Unit) {
    val colors = veenaColors
    Surface(
        color = colors.backgroundElement,
        shape = MaterialTheme.shapes.medium,
        onClick = onSetUp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        ) {
            Icon(
                Icons.Outlined.Keyboard,
                contentDescription = null,
                tint = AccentBlue,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.vk_banner_title),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                )
                Text(
                    stringResource(R.string.vk_banner_subtitle),
                    fontSize = 13.sp,
                    color = colors.textSecondary,
                )
            }
            TextButton(onClick = onSetUp) {
                Text(
                    stringResource(R.string.vk_banner_action),
                    color = AccentBlue,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.vk_banner_dismiss),
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** Lets the new text show before the store's rating sheet covers it. Matches iOS. */
private const val REVIEW_PROMPT_DELAY_MS = 1_500L
