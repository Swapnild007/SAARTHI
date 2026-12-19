# SAARTHI Android operator (openSkydive architecture)

## What changed
Upstream [openSkydive](https://github.com/ThinkFlowLab/openSkydive/tree/a4738ad1bc01ba22d5305ee55565b77ed58a9e69)
is a desktop application. Its Apache-2.0 bridge uses Python 3.11–3.13, openJiuwen computer-use,
desktop input/accessibility/screenshot backends and a local MCP connection.
The existing independently written `SkyDiveEngine` implements the single-task, handoff/drive,
Act/Dry/Guide, review, stop and verification lifecycle. The new Android host uses that same engine;
there is no second controller, synthetic two-button scene, extra model requirement or cloud service.

Android cannot grant an ordinary application universal desktop-style screen control. Google Play
Protect can block Internet-sideloaded applications declaring Accessibility, and Google Play's
Accessibility policy disallows general autonomous planning and execution. This APK does not declare
Accessibility, notification access, overlays, SMS, storage or Internet permissions. No rooting, local
ADB bridge, hidden service, security-setting changes or Play Protect workaround. This is a limited
Android-native operator, not full upstream desktop/MCP compatibility.

## Actual tasks (no model needed)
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
2. In Act mode, enter `Open Calculator` or select the installed calculator app. Review the exact
   proposed handoff; approve. Calculator must actually open. Return to the operator and confirm the
   result. Dry mode previews without opening it. Guide mode never dispatches.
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

Host contracts use the real SkyDiveEngine with a mock Android gateway. The CI emulator test installs
a separate test-only fixture app, checks Dry run, a real OS launcher handoff, confirmation, and a real
document picker cancellation. Test-only instrumentation is not packaged in the user APK.
Physical phone installation, real external app launch and file contents still require user testing.
The APK is a development build signed by GitHub Actions, not Play-reviewed.

References:
- [Upstream MCP bridge](https://github.com/ThinkFlowLab/openSkydive/blob/a4738ad1bc01ba22d5305ee55565b77ed58a9e69/bridge/openskydive_bridge/mcp_server.py)
- [Android common intents](https://developer.android.com/guide/components/intents-common)
- [Android Intent API](https://developer.android.com/reference/android/content/Intent)
- [Google Play Protect developer guidance](https://developers.google.com/android/play-protect/warning-dev-guidance)
- [Google Play Accessibility API policy](https://support.google.com/googleplay/android-developer/answer/10964491)
