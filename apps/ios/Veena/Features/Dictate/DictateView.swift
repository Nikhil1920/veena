import SwiftUI
import AVFoundation
import StoreKit
import SwiftData
import UniformTypeIdentifiers

/// Main dictation screen: transcript box with Copy/Clear, mic button with
/// hold-to-speak (default) or tap-to-speak, and audio-file import.
/// Mirrors veena-android DictateScreen.kt (incl. elapsed timer, pulse,
/// auto-scroll, language chip, and HOLD vs TAP permission handling).
struct DictateView: View {
    @Environment(AppEnvironment.self) private var environment
    @Environment(\.modelContext) private var modelContext
    @Environment(\.requestReview) private var requestReview
    @State private var text = ""
    @State private var textRevision = 0
    /// Height the screen has, which shrinks for the system keyboard.
    @State private var screenHeight = CGFloat.infinity
    /// The Veena keyboard is up in this app, ready to dictate.
    @State private var veenaKeyboardShown = false
    @State private var veenaKeyboardObservers: [DarwinNotificationObserver] = []
    @State private var isRecording = false
    @State private var isTranscribing = false
    /// Fraction of a long transcription done; nil while unknown, and for
    /// clips short enough to run in a single window.
    @State private var transcribeProgress: Double?
    /// The running transcription, kept so it can be cancelled.
    @State private var transcription: Task<Void, Never>?
    /// Cancel was requested; the engine stops at the end of its current window.
    @State private var isCancelling = false
    /// Text of the recording in progress, shown until its transcript replaces
    /// it; empty when there is none. Its last words can still change.
    @State private var liveText = ""
    @State private var live: LiveDictation?
    #if DEBUG
    @State private var testAudio: DebugMicAudio?
    #endif
    @State private var lastRecording: Recording?
    @State private var errorMessage: String?
    @State private var showImporter = false
    @State private var showLanguagePicker = false
    @State private var elapsedMs: Int64 = 0
    @State private var startedAt = Date()
    @State private var pulsePhase = false
    @State private var keyboardReady = true
    @AppStorage("keyboardBannerDismissed") private var keyboardBannerDismissed = false

    var body: some View {
        VStack(spacing: 16) {
            header

            if !keyboardReady && !keyboardBannerDismissed && !isEditingCramped {
                keyboardBanner
            }

            transcriptBox

            // While it plays, its pause button stays.
            if let lastRecording,
               !isEditingCramped || environment.player.playingPath == lastRecording.fileURL.path,
               FileManager.default.fileExists(atPath: lastRecording.fileURL.path) {
                playbackPill(lastRecording)
            }

            if showsKeyPanel {
                keyPanel
            }
        }
        .padding(.horizontal, 24)
        .padding(.bottom, showsKeyPanel ? 0 : 12)
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { screenHeight = $0 }
        .background(VeenaColors.background.ignoresSafeArea())
        .alert("Veena", isPresented: Binding(
            get: { errorMessage != nil },
            set: { if !$0 { errorMessage = nil } }
        )) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(errorMessage ?? "")
        }
        .fileImporter(
            isPresented: $showImporter,
            allowedContentTypes: [.audio]
        ) { result in
            if case .success(let url) = result {
                importAudio(url)
            }
        }
        .sheet(isPresented: $showLanguagePicker) {
            NavigationStack {
                DictateLanguagePickerSheet(isPresented: $showLanguagePicker)
            }
        }
        // Elapsed timer while recording
        .task(id: isRecording) {
            if isRecording {
                startedAt = Date()
                while isRecording && !Task.isCancelled {
                    elapsedMs = Int64(Date().timeIntervalSince(startedAt) * 1000)
                    try? await Task.sleep(nanoseconds: 200_000_000)
                }
            } else {
                elapsedMs = 0
            }
        }
        // Pulse animation driver
        .onAppear { withAnimation(.easeInOut(duration: 0.65).repeatForever(autoreverses: true)) { pulsePhase = true } }
        .onAppear { keyboardReady = KeyboardSetupStatus.read(models: environment.models).isComplete }
        .onAppear(perform: watchVeenaKeyboard)
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardDidHideNotification)) { _ in
            veenaKeyboardShown = false
        }
        .onChange(of: environment.showKeyboardSetup) { _, showing in
            if !showing { keyboardReady = KeyboardSetupStatus.read(models: environment.models).isComplete }
        }
        .onChange(of: isRecording) { _, recording in
            if recording {
                pulsePhase = false
                withAnimation(.easeInOut(duration: 0.65).repeatForever(autoreverses: true)) { pulsePhase = true }
            }
        }
        // UI-test hook: `simctl launch ... -transcribe <name>` runs a file
        // from Documents/ through the same import path the picker uses.
        .task {
            let args = ProcessInfo.processInfo.arguments
            guard let flag = args.firstIndex(of: "-transcribe"),
                  args.indices.contains(flag + 1) else { return }
            let name = args[flag + 1]
            for _ in 0..<60 {
                if engineState.isReady { break }
                try? await Task.sleep(nanoseconds: 500_000_000)
            }
            guard engineState.isReady else { return }
            let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            let url = docs.appendingPathComponent(name)
            guard FileManager.default.fileExists(atPath: url.path) else { return }
            importAudio(url)
        }
    }

    // MARK: Header — title + share, then a card with status and language
    // (mirrors Android HomeHeader.kt)

    private var header: some View {
        VStack(spacing: 10) {
            HStack {
                Text("Veena")
                    .font(.system(size: 28, weight: .bold))
                    .foregroundStyle(VeenaColors.textPrimary)
                Spacer()
                ShareLink(item: ShareMessage.text(for: environment.selectedLanguage)) {
                    Image(systemName: "square.and.arrow.up")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(VeenaColors.textPrimary)
                        .frame(width: 40, height: 40)
                        .background(Circle().fill(VeenaColors.backgroundElement))
                }
                .accessibilityLabel("Share Veena")
            }
            statusCard
        }
        .padding(.top, 12)
    }

    // MARK: Keyboard setup banner — until the keyboard is set up or dismissed

    private var keyboardBanner: some View {
        HStack(spacing: 12) {
            Image(systemName: "keyboard")
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(VeenaColors.accent)
            VStack(alignment: .leading, spacing: 2) {
                Text("Dictate in any app")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VeenaColors.textPrimary)
                Text("Add the Veena keyboard")
                    .font(.footnote)
                    .foregroundStyle(VeenaColors.textSecondary)
            }
            Spacer()
            Button("Set up") { environment.showKeyboardSetup = true }
                .font(.subheadline.weight(.semibold))
            Button {
                keyboardBannerDismissed = true
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(VeenaColors.textSecondary)
            }
            .accessibilityLabel("Dismiss")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(RoundedRectangle(cornerRadius: 12).fill(VeenaColors.backgroundElement))
    }

    // MARK: Status pill (with pulsing dot, elapsed timer — mirrors Android)

    /// The keyboard shares the engine: its loads and failures in another
    /// model don't block the app, which loads its own model on demand.
    private var engineState: RustEngine.State {
        environment.engine.state(forLanguage: environment.languageCode ?? "", models: environment.models)
    }

    private var statusCard: some View {
        HStack(spacing: 8) {
            Circle()
                .fill(statusColor)
                .frame(width: 8, height: 8)
                .opacity(isRecording ? (pulsePhase ? 0.9 : 0.35) : 1)
            Text(statusText)
                .font(.system(size: 14))
                .foregroundStyle(VeenaColors.textSecondary)
                .lineLimit(1)
            Spacer(minLength: 8)
            if let lang = environment.selectedLanguage {
                Button { showLanguagePicker = true } label: {
                    HStack(spacing: 2) {
                        Text("\(lang.nativeName) · \(lang.name)")
                            .font(.system(size: 13, weight: .medium))
                            .lineLimit(1)
                        Image(systemName: "chevron.down")
                            .font(.system(size: 11, weight: .semibold))
                    }
                    .foregroundStyle(VeenaColors.textPrimary)
                    .padding(.leading, 14)
                    .padding(.trailing, 10)
                    .padding(.vertical, 8)
                    .background(Capsule().fill(VeenaColors.background))
                }
                .buttonStyle(.plain)
                .accessibilityHint("Change language")
            }
        }
        .padding(.leading, 16)
        .padding(.trailing, 6)
        .padding(.vertical, 6)
        .background(VeenaColors.backgroundElement)
        // A thin bar along the bottom edge tracks a running transcription.
        .overlay(alignment: .bottom) {
            if isTranscribing {
                TranscribeProgressBar(fraction: transcribeProgress)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 16))
    }

    private var statusColor: Color {
        if isRecording { return VeenaColors.recording }
        if isTranscribing { return VeenaColors.initializing }
        if case .ready = engineState { return VeenaColors.ready }
        if case .failed = engineState { return VeenaColors.recording }
        return VeenaColors.initializing
    }

    private var statusText: String {
        if isRecording { return "Recording · \(formatDuration(elapsedMs))" }
        if isCancelling { return "Cancelling..." }
        if isTranscribing {
            return transcribeProgress.map { "Transcribing... \(Int($0 * 100))%" } ?? "Transcribing..."
        }
        if case .ready = engineState { return "Ready" }
        if case .failed = engineState { return "Model failed to load" }
        return "Loading model..."
    }

    // MARK: Transcript box with auto-scroll + Copy/Clear with icons

    private var transcriptBox: some View {
        VStack(spacing: 0) {
            ScrollViewReader { proxy in
                ScrollView {
                    ZStack(alignment: .topLeading) {
                        if liveText.isEmpty {
                            TextEditor(text: $text)
                                .scrollContentBackground(.hidden)
                                .foregroundStyle(VeenaColors.textPrimary)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .font(.body)
                                .lineSpacing(4)
                                .scrollDisabled(true)
                                .fixedSize(horizontal: false, vertical: true)
                                .frame(maxWidth: .infinity, minHeight: 140, alignment: .topLeading)
                        } else {
                            // Read-only while live text is up: the transcript
                            // replaces it, and edits in between would be lost.
                            // The padding puts it where the editor's text sits.
                            (Text(text.isBlank ? "" : text + separator)
                                .foregroundStyle(VeenaColors.textPrimary)
                             + Text(liveText)
                                .foregroundStyle(VeenaColors.textSecondary))
                                .font(.body)
                                .lineSpacing(4)
                                .padding(.horizontal, 17)
                                .padding(.vertical, 16)
                                .frame(maxWidth: .infinity, minHeight: 140, alignment: .topLeading)
                        }
                        if text.isEmpty && liveText.isEmpty {
                            Text("Transcribed text will appear here...")
                                .foregroundStyle(Color(uiColor: .placeholderText))
                                .padding(.horizontal, 17)
                                .padding(.top, 16)
                                .allowsHitTesting(false)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .topLeading)
                    Color.clear.frame(height: 1).id("transcriptBottom")
                }
                .background(VeenaColors.backgroundElement)
                .onChange(of: textRevision) { _, _ in
                    DispatchQueue.main.async {
                        withAnimation(.easeOut(duration: 0.2)) {
                            proxy.scrollTo("transcriptBottom", anchor: .bottom)
                        }
                    }
                }
                // Live text grows at the end: keep it in view.
                .onChange(of: liveText) { _, _ in
                    DispatchQueue.main.async {
                        proxy.scrollTo("transcriptBottom", anchor: .bottom)
                    }
                }
            }

            HStack {
                Button {
                    UIPasteboard.general.string = text
                } label: {
                    Label("Copy", systemImage: "doc.on.doc")
                        .font(.subheadline)
                }
                .disabled(text.isEmpty)

                Spacer()

                Button {
                    text = ""
                } label: {
                    Label("Clear", systemImage: "trash")
                        .font(.subheadline)
                }
                .disabled(text.isEmpty)
            }
            .foregroundStyle(VeenaColors.textSecondary)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(VeenaColors.backgroundElement)
        }
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .frame(maxHeight: .infinity)
    }

    /// The system keyboard has taken so much of the screen that everything but
    /// the text and its keys makes way.
    private var isEditingCramped: Bool { screenHeight < 560 }

    /// Veena's keyboard has the same keys. The mic stays for a recording or
    /// transcription under way, which it stops.
    private var showsKeyPanel: Bool {
        !(isEditingCramped && veenaKeyboardShown) || isRecording || isTranscribing
    }

    /// iOS doesn't say which keyboard is up, so Veena's says so itself.
    private func watchVeenaKeyboard() {
        guard veenaKeyboardObservers.isEmpty else { return }
        veenaKeyboardObservers = [
            DarwinNotificationObserver(name: KeyboardBridge.shownNotification) { veenaKeyboardShown = true },
            DarwinNotificationObserver(name: KeyboardBridge.hiddenNotification) { veenaKeyboardShown = false },
        ]
    }

    /// What goes between the text and a dictation added to it.
    private var separator: String {
        Punctuation.needsSpace(after: text) ? " " : ""
    }

    /// Off under live text, which has the editor's place.
    private var canType: Bool { !isRecording && liveText.isEmpty }

    /// Deletes at the cursor, or at the end while the text isn't being edited.
    private func deleteBackward() {
        guard canType, !text.isEmpty else { return }
        if let editor = UITextView.focused {
            editor.deleteBackward()
        } else {
            // An emoji goes as a whole, however many code points it takes; a
            // written syllable goes sign by sign, as with any keyboard.
            // Mirrors veena-android's backspaceLength.
            if text.last?.isLetter == true {
                text.unicodeScalars.removeLast()
            } else {
                text.removeLast()
            }
            textRevision += 1
        }
    }

    /// Types a punctuation mark, a space or a new line at the cursor, or at the end
    /// while the text isn't being edited.
    private func type(_ mark: String) {
        guard canType else { return }
        if let editor = UITextView.focused {
            let selection = editor.selectedRange
            let before = (editor.text as NSString).substring(to: selection.location)
            if selection.length == 0, Punctuation.replacesSpace(mark, textBefore: before) {
                editor.deleteBackward()
                editor.insertText(mark + " ")
            } else {
                editor.insertText(mark)
            }
        } else {
            if Punctuation.replacesSpace(mark, textBefore: text) {
                text = text.dropLast() + mark + " "
            } else {
                text += mark
            }
            textRevision += 1
        }
    }

    private func playbackPill(_ recording: Recording) -> some View {
        Button {
            environment.player.toggle(path: recording.fileURL.path)
        } label: {
            HStack(spacing: 8) {
                Image(systemName: environment.player.playingPath == recording.fileURL.path ? "pause.fill" : "play.fill")
                    .font(.caption)
                Text(environment.player.playingPath == recording.fileURL.path ? "Pause Audio" : "Play Last Recording · \(formatDuration(Int64(recording.duration * 1000)))")
                    .font(.footnote.weight(.semibold))
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 20)
            .padding(.vertical, 8)
            .background(Capsule().fill(VeenaColors.accent))
        }
    }

    /// Laid out like the voice keyboard: the hint, the mic between two round
    /// keys, punctuation, then space and return. Mirrors veena-android's
    /// DictateScreen. A short screen, such as one with the system keyboard
    /// up, keeps its height for the text.
    private var keyPanel: some View {
        VStack(spacing: 0) {
            if !isEditingCramped { hintLabel }
            controls
            if screenHeight >= 380 {
                HStack(spacing: 4) {
                    ForEach(Punctuation.keys(forLanguage: environment.languageCode)) { key in
                        TextKey(label: key.name, action: { type(key.mark) }) {
                            Text(key.mark).font(.system(size: 20))
                        }
                    }
                }
                .frame(height: 42)
                .padding(.top, 14)
                .disabled(!canType)
            }
            if screenHeight >= 620 {
                HStack(spacing: 4) {
                    TextKey(label: "space", action: { type(" ") }) {
                        Text("space").font(.system(size: 15))
                    }
                    TextKey(label: "New line", action: { type("\n") }) {
                        Image(systemName: "return").font(.system(size: 17))
                    }
                    .frame(width: 92)
                }
                .frame(height: 42)
                .padding(.top, 6)
                .disabled(!canType || text.isEmpty)
            }
        }
        .padding(.bottom, 12)
    }

    private var controls: some View {
        HStack(spacing: 0) {
            // Doubles as the cancel button while a transcription runs.
            Button {
                if isTranscribing {
                    cancelTranscription()
                } else {
                    showImporter = true
                }
            } label: {
                Image(systemName: isTranscribing ? "xmark" : "folder")
                    .font(.title3)
                    .foregroundStyle(VeenaColors.textSecondary)
                    .frame(width: 56, height: 56)
                    .background(Circle().fill(VeenaColors.backgroundElement))
            }
            .disabled(isCancelling)
            .accessibilityLabel(isTranscribing ? "Cancel transcription" : "Import recording")

            Spacer()

            micButton

            Spacer()

            Button(action: deleteBackward) {
                Image(systemName: "delete.left")
                    .font(.title3)
                    .foregroundStyle(VeenaColors.textSecondary)
                    .frame(width: 56, height: 56)
                    .background(Circle().fill(VeenaColors.backgroundElement))
            }
            .disabled(!canType || text.isEmpty)
            .opacity(canType && !text.isEmpty ? 1 : 0.5)
            .accessibilityLabel("Backspace")
        }
    }

    /// Hold-to-speak by default; tap-to-speak when chosen in Settings.
    private var micButton: some View {
        let ready: Bool = {
            if case .ready = engineState { return true }
            return false
        }()
        let disabled = !ready || isTranscribing

        // Unified enabled flag — hold gesture only when HOLD and not disabled
        let holdEnabled = environment.micMode == .hold && !disabled

        return ZStack {
            if isRecording {
                Circle()
                    .fill(VeenaColors.recording)
                    .frame(width: 94, height: 94)
                    .opacity(pulsePhase ? 0.32 : 0.12)
            }
            Circle()
                .fill(micFill(ready: ready))
                .frame(width: 72, height: 72)
                .overlay {
                    if isTranscribing, let fraction = transcribeProgress {
                        ZStack {
                            Circle().stroke(.white.opacity(0.3), lineWidth: 3)
                            Circle()
                                .trim(from: 0, to: fraction)
                                .stroke(.white, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                                .rotationEffect(.degrees(-90))
                                .animation(.easeOut, value: fraction)
                        }
                        .frame(width: 28, height: 28)
                    } else if isTranscribing {
                        ProgressView().tint(.white)
                    } else {
                        Image(systemName: "mic.fill")
                            .font(.system(size: 26))
                            .foregroundStyle(.white)
                    }
                }
                .opacity(disabled && !isRecording ? 0.5 : 1)
        }
        // The halo spills over: laid out, it would push the screen up.
        .frame(width: 72, height: 72)
        .onTapGesture {
            guard environment.micMode == .tap else { return }
            if isRecording {
                stopAndTranscribe()
            } else if ready && !isTranscribing {
                beginRecording()
            }
        }
        .simultaneousGesture(holdGesture(enabled: holdEnabled))
    }

    private func holdGesture(enabled: Bool) -> some Gesture {
        LongPressGesture(minimumDuration: 0.05, maximumDistance: 60)
            .sequenced(before: DragGesture(minimumDistance: 0, coordinateSpace: .local))
            .onChanged { value in
                switch value {
                case .first(true):
                    if enabled && !isRecording {
                        beginRecording()
                    }
                default:
                    break
                }
            }
            .onEnded { _ in
                if isRecording && environment.micMode == .hold {
                    stopAndTranscribe()
                }
            }
    }

    private func micFill(ready: Bool) -> Color {
        if isRecording { return VeenaColors.recording }
        return ready ? VeenaColors.accent : VeenaColors.backgroundSelected
    }

    private var hintLabel: some View {
        Text(hintText)
            .font(.caption)
            .foregroundStyle(VeenaColors.textSecondary)
            .multilineTextAlignment(.center)
            .padding(.bottom, 14)
    }

    private var hintText: String {
        if isCancelling { return "Stopping..." }
        if isTranscribing { return "Tap × to cancel" }
        switch environment.micMode {
        case .hold:
            return isRecording ? "Release to transcribe" : "Hold to record, release to transcribe"
        case .tap:
            return isRecording ? "Tap again to stop" : "Tap to record & transcribe"
        }
    }

    // MARK: Actions — mirror Android permission HOLD vs TAP distinction

    private func beginRecording() {
        // Pre-check: engine must be ready (hold gesture already checks, but TAP path also needs it)
        guard case .ready = engineState else {
            errorMessage = "Model not ready yet"
            return
        }
        guard !isTranscribing else { return }

        let status = AVAudioSession.sharedInstance().recordPermission
        switch status {
        case .granted:
            startEngineRecording()
        case .denied:
            errorMessage = "Microphone permission is required for dictation"
        case .undetermined:
            AVAudioSession.sharedInstance().requestRecordPermission { granted in
                DispatchQueue.main.async {
                    guard granted else {
                        errorMessage = "Microphone permission is required for dictation"
                        return
                    }
                    // HOLD mode: finger that triggered the prompt is long gone — don't auto-start
                    if environment.micMode == .tap {
                        startEngineRecording()
                    }
                }
            }
        @unknown default:
            AVAudioSession.sharedInstance().requestRecordPermission { granted in
                DispatchQueue.main.async {
                    if granted && environment.micMode == .tap {
                        startEngineRecording()
                    } else if !granted {
                        errorMessage = "Microphone permission is required for dictation"
                    }
                }
            }
        }
    }

    private func startEngineRecording() {
        // The keyboard session holds the microphone through its own engine.
        environment.keyboardSession.endSession()
        do {
            try AVAudioSession.sharedInstance().setCategory(.playAndRecord, options: [.defaultToSpeaker, .allowBluetooth])
            try AVAudioSession.sharedInstance().setActive(true)
            let url = recordingsDirectory.appendingPathComponent("rec_\(Int(Date().timeIntervalSince1970 * 1000)).wav")
            try environment.recorder.start(outputURL: url)
            isRecording = true
            startLiveText()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    /// Starts showing the recording's text as it is spoken.
    private func startLiveText() {
        let audioFrom: (Int) -> [Float]
        #if DEBUG
        let testAudio = DebugMicAudio.load()
        self.testAudio = testAudio
        audioFrom = testAudio.map { $0.samples(from:) } ?? environment.recorder.samples(from:)
        #else
        audioFrom = environment.recorder.samples(from:)
        #endif
        guard environment.liveTranscription else { return }
        live = LiveDictation(
            engine: environment.engine,
            models: environment.models,
            languageCode: environment.languageCode ?? "",
            audioFrom: audioFrom
        ) { text in
            liveText = text
        }
    }

    private func dropLiveText(_ live: LiveDictation?) {
        Task {
            await live?.cancel()
            liveText = ""
        }
    }

    private func stopAndTranscribe() {
        guard isRecording else { return }
        isRecording = false
        let live = live
        self.live = nil

        guard let recording = environment.recorder.stop() else {
            dropLiveText(live)
            isTranscribing = false
            return
        }
        lastRecording = recording

        // Skip inference for too-short recordings (Android MIN 400ms)
        guard recording.duration > 0.4 else {
            dropLiveText(live)
            isTranscribing = false
            return
        }

        isTranscribing = true
        transcribeProgress = nil

        var samples = recording.samples
        #if DEBUG
        if let testAudio { samples = testAudio.samples }
        #endif
        let code = environment.languageCode ?? ""
        transcription = Task.detached(priority: .userInitiated) { [weak environment] in
            guard let environment else { return }
            do {
                // The live session has most of the recording transcribed
                // already; without it, or if it failed, all of it is done now.
                let transcript: String
                if let finished = await live?.finish(samples) {
                    transcript = finished
                } else {
                    try Task.checkCancellation()
                    transcript = try environment.engine.transcribe(
                        samples, languageCode: code, models: environment.models,
                        progress: reportProgress
                    )
                }
                if !transcript.isBlank {
                    await MainActor.run { [weak environment] in
                        guard let environment else { return }
                        append(transcript)
                        saveHistory(environment, transcript: transcript, recording: recording, source: "mic")
                    }
                } else {
                    await MainActor.run {
                        errorMessage = "No speech recognized"
                    }
                }
            } catch is CancellationError {
                // Cancelled from the UI; the recording stays playable.
            } catch {
                await MainActor.run {
                    errorMessage = error.localizedDescription
                }
            }
            await MainActor.run { finishTranscription() }
        }
    }

    private func importAudio(_ url: URL) {
        guard case .ready = engineState else {
            errorMessage = "Model not ready yet"
            return
        }
        let accessed = url.startAccessingSecurityScopedResource()
        defer { if accessed { url.stopAccessingSecurityScopedResource() } }

        let displayName = url.lastPathComponent
        let ext = url.pathExtension.isEmpty ? "wav" : url.pathExtension
        let dest = recordingsDirectory.appendingPathComponent("imp_\(Int(Date().timeIntervalSince1970 * 1000)).\(ext)")
        do {
            if FileManager.default.fileExists(atPath: dest.path) {
                try FileManager.default.removeItem(at: dest)
            }
            try FileManager.default.copyItem(at: url, to: dest)
        } catch {
            errorMessage = error.localizedDescription
            return
        }

        isTranscribing = true
        transcribeProgress = nil
        let fileURL = dest
        let code = environment.languageCode ?? ""
        transcription = Task.detached(priority: .userInitiated) { [weak environment] in
            guard let environment else { return }
            do {
                let transcript = try environment.engine.transcribeFile(
                    at: fileURL, languageCode: code, models: environment.models,
                    progress: reportProgress
                ) { u in
                    try AudioFileDecoder.decodeToMono16k(url: u)
                }
                await MainActor.run { [weak environment] in
                    guard let environment else { return }
                    if !transcript.isBlank {
                        append(transcript)
                        saveHistory(environment, transcript: transcript, importedURL: fileURL, source: "import")
                    } else {
                        errorMessage = "No speech recognized in \(displayName)"
                        try? FileManager.default.removeItem(at: fileURL)
                    }
                }
            } catch is CancellationError {
                try? FileManager.default.removeItem(at: fileURL)
            } catch {
                await MainActor.run {
                    errorMessage = error.localizedDescription
                }
            }
            await MainActor.run { finishTranscription() }
        }
    }

    /// Stops the running transcription; nothing is kept from a cancelled run.
    private func cancelTranscription() {
        guard let transcription else { return }
        isCancelling = true
        transcription.cancel()
    }

    private func finishTranscription() {
        liveText = ""
        isTranscribing = false
        isCancelling = false
        transcribeProgress = nil
        transcription = nil
    }

    private func append(_ value: String) {
        text = text.isBlank ? value : text + separator + value
        textRevision += 1
    }

    /// Engine progress arrives on the transcribing thread.
    nonisolated private func reportProgress(completed: Int, total: Int) {
        guard total > 1 else { return }
        let fraction = Double(completed) / Double(total)
        Task { @MainActor in transcribeProgress = fraction }
    }

    private func saveHistory(
        _ environment: AppEnvironment,
        transcript: String,
        recording: Recording? = nil,
        importedURL: URL? = nil,
        source: String
    ) {
        let entry = HistoryEntry(
            createdAt: Date(),
            languageCode: environment.languageCode ?? "",
            transcript: transcript,
            audioPath: recording?.fileURL.path ?? importedURL?.path ?? "",
            durationMs: (recording.map { $0.duration } ?? 0) * 1000,
            source: source
        )
        modelContext.insert(entry)
        try? modelContext.save()
        ReviewPrompt.recordDictation()
        requestReviewIfDue()
    }

    /// Once Veena is used regularly, a finished dictation brings up the App
    /// Store's rating sheet a moment after its text lands, unless the next
    /// recording has already started. Mirrors Android's DictateScreen.
    private func requestReviewIfDue() {
        guard ReviewPrompt.isDue() else { return }
        Task { @MainActor in
            // Let the new text show before the sheet covers it.
            try? await Task.sleep(for: .milliseconds(1500))
            guard !isRecording, !isTranscribing else { return }
            ReviewPrompt.markRequested()
            requestReview()
        }
    }

    private var recordingsDirectory: URL {
        let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("recordings", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func formatDuration(_ ms: Int64) -> String {
        let totalSeconds = ms / 1000
        return String(format: "%d:%02d", totalSeconds / 60, totalSeconds % 60)
    }
}

/// Sheet that mirrors Android's picker/{mode} + download/{mode}/{lang} for
/// mode= dictate. The Conversation screen's language chip opens it too.
struct DictateLanguagePickerSheet: View {
    @Environment(AppEnvironment.self) private var environment
    @Environment(\.dismiss) private var dismiss
    @Binding var isPresented: Bool
    @State private var path = NavigationPath()

    var body: some View {
        NavigationStack(path: $path) {
            LanguagePickerView(mode: .dictate) { code in
                let def = ModelCatalog.model(forLanguage: code)
                if environment.models.isDownloaded(def) {
                    environment.languageCode = code
                    isPresented = false
                } else {
                    path.append(code)
                }
            }
            .navigationDestination(for: String.self) { code in
                ModelDownloadView(languageCode: code, mode: .dictate, onSuccess: {
                    environment.languageCode = code
                    isPresented = false
                }, onDismiss: {
                    // pop only the download, keep picker
                    if !path.isEmpty { path.removeLast() }
                })
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { isPresented = false }
                }
            }
        }
    }
}

/// A small key in the panel under the transcript.
private struct TextKey<Label: View>: View {
    let label: String
    let action: () -> Void
    @ViewBuilder let content: () -> Label

    var body: some View {
        Button(action: action) {
            content()
                .foregroundStyle(VeenaColors.textPrimary)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(RoundedRectangle(cornerRadius: 8).fill(VeenaColors.backgroundElement))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

private extension UITextView {
    /// The text view being edited. SwiftUI's `TextEditor` only gives out its
    /// cursor from iOS 18, so the key goes through the UIKit view under it.
    static var focused: UITextView? {
        FocusProbe.found = nil
        UIApplication.shared.sendAction(#selector(UIResponder.reportFocus), to: nil, from: nil, for: nil)
        return FocusProbe.found as? UITextView
    }
}

private enum FocusProbe {
    static weak var found: UIResponder?
}

private extension UIResponder {
    /// Sent to no one in particular, an action reaches the first responder.
    @objc func reportFocus() { FocusProbe.found = self }
}

extension String {
    var isBlank: Bool { trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
}

/// 3 pt bar: fills to [fraction], or slides a segment back and forth while
/// the fraction is unknown.
private struct TranscribeProgressBar: View {
    let fraction: Double?

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Rectangle().fill(VeenaColors.backgroundSelected)
                if let fraction {
                    Rectangle()
                        .fill(VeenaColors.accent)
                        .frame(width: geo.size.width * min(max(fraction, 0), 1))
                        .animation(.easeOut(duration: 0.2), value: fraction)
                } else {
                    TimelineView(.animation) { context in
                        let t = context.date.timeIntervalSinceReferenceDate
                        let phase = (sin(t * 2.5) + 1) / 2
                        Rectangle()
                            .fill(VeenaColors.accent)
                            .frame(width: geo.size.width * 0.3)
                            .offset(x: geo.size.width * 0.7 * phase)
                    }
                }
            }
        }
        .frame(height: 3)
    }
}
