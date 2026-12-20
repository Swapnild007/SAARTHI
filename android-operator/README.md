# SAARTHI Voice Operator 0.4 (openSkydive architecture)

## What changed
Upstream [openSkydive](https://github.com/ThinkFlowLab/openSkydive/tree/a4738ad1bc01ba22d5305ee55565b77ed58a9e69)
is a desktop application. Its Apache-2.0 bridge uses Python 3.11–3.13, openJiuwen computer-use,
desktop input/accessibility/screenshot backends and a local MCP connection.
The existing independently written `SkyDiveEngine` implements the single-task, handoff/drive,
Act/Dry/Guide, review, stop and verification lifecycle. The Android host uses that same engine;
there is no second controller, synthetic two-button scene or cloud service. Voice uses Android’s
dedicated on-device speech recognizer when available. No bundled language/vision model is needed.

Android cannot grant an ordinary application universal desktop-style screen control. Google Play
Protect can block Internet-sideloaded applications declaring Accessibility, and Google Play's
Accessibility policy disallows general autonomous planning and execution. This APK requests only optional microphone permission for tap-initiated recognition. It does not declare
Accessibility, notification access, overlays, SMS, storage or Internet permissions. No rooting, local
ADB bridge, hidden service, security-setting changes or Play Protect workaround. This is a limited
Android-native operator, not full upstream desktop/MCP compatibility.

## Voice-first operation
1. Tap **Speak & run**. The first time, Android asks for microphone access. Grant only if desired;
   then tap again and say "Open Calculator". English (India) is the default, with English (US)
   and English (UK) in More options.
2. A final, uniquely recognized app-launch command in Act mode directly launches the real app.
   No app selection, review screen or manual verification is required. On return the host reports
   the handoff was sent, not that it independently verified the external app. It is ready for the
   next command. Type the same command and tap Run command if speech is unavailable.
3. Low-confidence or conflicting recognized alternatives require review. Unknown or ambiguous app
   names are refused, not guessed. Calendar, note editor and document actions still require review;
   Dry and Guide never dispatch. "Review app launches before opening" restores the explicit review
   and verification flow.
4. Recognition is foreground-only using `SpeechRecognizer.createOnDeviceSpeechRecognizer`, never the
   generic network-capable recognition factory. The app checks on-device service availability,
   supplies an offline preference, ignores partial results, does not store audio or transcripts,
   and destroys the recognition session on cancellation, completion, error, timeout or leaving
   the foreground. No background wake word or continuous listening. The phone must provide a
   supported offline recognizer and language. If not, use typed commands; no online fallback.
5. Voice commands use a bounded local grammar (e.g. "Saarthi, please open the calculator app",
   "draft calendar event titled Meeting", "create a text file named test dot txt containing Hello").
   Speech recognition is only transcription: this is not an arbitrary language-model agent.

## Actual tasks (no SAARTHI model download needed)
- `Open Calculator` (or select an installed application; the exact visible launcher component is used).
  The operating system starts the real external app; we do not read or tap it. Return and verify.
- `Open note editor`: uses Android ACTION_CREATE_NOTE. Only if a compatible handler exists. Write
  and save in that app yourself.
- `Draft calendar event: SAARTHI test`: opens an event editor through ACTION_INSERT with the approved
  title, where the user sets the date/time and saves. No automatic calendar write.
- `Create text file saarthi-test.txt: Hello from SAARTHI`: Android's ACTION_CREATE_DOCUMENT picker
  asks where to create the document. After the user selects a destination, only the reviewed UTF-8
  text is written via the granted content URI. No broad filesystem access or persistable URI grants.
  Use a **new** filename; Android may ask whether to replace/reuse an existing document. Cancel if
  unsure. A provider failure may leave an empty or partial file; verify manually. Provider availability
  and whether a selected provider syncs externally depend on the device and the user's choices.

## First phone acceptance test
1. Download the signed debug APK from the successful Actions artifact named SAARTHI-Android-Operator.
   Install and open it without compromising Play Protect. The previous Vision Lab remains separate.
2. First test the typed quick path: enter `Open Calculator` and tap Run command. Calculator must
   actually open. Return; no separate result confirmation is required for quick launches.
   Next, grant the optional microphone permission. Tap Speak & run and say "Open Calculator".
   Test with airplane mode enabled to check real on-device speech. If voice is unavailable,
   record the exact error instead of enabling network fallback. Dry mode previews without opening
   it, Guide never dispatches, and the review-app-launches option restores manual review.
3. In Act mode, create `saarthi-test.txt` using the sample text. Select a new file in local
   Downloads/Documents in Android's picker. Return and check the write receipt; independently open
   the file using your phone's file manager and check the text. Confirm only if correct.
4. Optional: open note editor/calendar draft when a handler is present. Cancel the final editor
   unless you intend to save. Use airplane mode for the offline test.
5. Try Stop before approval, and cancel the file picker. No automatic retry. Stopping cannot undo a
   handoff or write already requested. Tasks are not resumed silently after process death.

## Architecture / scope
`Commands` resolves only a bounded command grammar against actual launcher activities. It does not
pretend to be an LLM. `OperatorTask` uses the canonical core handoff or drive route, one capability
per task, one-use review tickets, rechecks availability and exact evidence and distinguishes Android
request acceptance from user-verified completion. Its frame is a capability inventory, not screen
pixels; CLICK c1 represents an approved capability selection, never a tap on another app.
`OperatorActivity` maps the approved immutable command to four documented Android intents and holds
approval in the foreground. The existing vision and accessibility adapters are not used by this APK.
MCP-compatible transport, local model planning, screen observation, and multi-app arbitrary clicking
are explicitly not included. They must be evaluated separately; no distribution-policy bypass.

Host contracts use the real SkyDiveEngine with a mock Android gateway. Final speech transcripts and
quick-launch eligibility are separately tested using synthetic recognition results. The CI emulator test
installs a separate test-only fixture app, checks Dry run, both quick and reviewed real OS launcher
handoffs, confirmation, and a real document picker cancellation. It does not test a real microphone
or a real offline speech engine. Test-only instrumentation is not packaged in the user APK.
The user confirmed the previous 0.3 Calculator launch worked on the OPPO Find X9. The new voice build,
on-device recognition availability, and file contents still require phone testing.
The APK is a development build signed by GitHub Actions, not Play-reviewed.

References:
- [Upstream MCP bridge](https://github.com/ThinkFlowLab/openSkydive/blob/a4738ad1bc01ba22d5305ee55565b77ed58a9e69/bridge/openskydive_bridge/mcp_server.py)
- [Android common intents](https://developer.android.com/guide/components/intents-common)
- [Android on-device speech recognition](https://developer.android.com/reference/android/speech/SpeechRecognizer)
- [Android Intent API](https://developer.android.com/reference/android/content/Intent)
- [Google Play Protect developer guidance](https://developers.google.com/android/play-protect/warning-dev-guidance)
- [Google Play Accessibility API policy](https://support.google.com/googleplay/android-developer/answer/10964491)

### Offline text preview (0.5)

On an ARM64 Android 14+ phone, use **Ask offline** to import the
[Qwen2.5-0.5B-Instruct Q4_K_M GGUF](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/blob/main/qwen2.5-0.5b-instruct-q4_k_m.gguf)
from Android Files once. SAARTHI verifies the same SHA-256 as the core CI,
copies the file to app-private storage, and loads the model locally for each
question. The download and app copy take roughly 491 MB each. The file picker
does not grant broad storage access. The model can be removed in the same screen.

This is short text generation only, with a two-thread cap, up to 128 generated
tokens and a 45-second decode deadline. It cannot dispatch any app action,
write notes, or use the internet. Prompts and replies are not saved by the
screen. Closing the screen discards late results; the current native request
may run until its deadline. ARM64 build verification and emulator navigation
do not verify reply quality, latency or thermals on a real phone.

### Installing beside a legacy Operator build

The CI package **SAARTHI Preview** deliberately uses
`io.saarthi.operator.preview`, leaving the original
`io.saarthi.operator` installation and its files untouched. The 0.3, 0.4 and
early 0.5 downloads used different debug certificates and are not
in-place updates for each other. Preview artifacts are test builds; do not
promise upgrades of the preview package across runners until a dedicated,
protected signing identity is configured and an actual upgrade is tested.
Do not place the private signing key in source control.
