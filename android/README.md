# SAARTHI Android Edition — openSkydive-based execution design (alpha)

A native Android adaptation of the handoff and visible-task design of the
independent Apache-2.0 [ThinkFlowLab/openSkydive](https://github.com/ThinkFlowLab/openSkydive)
project. This is original Android code; no other computer/phone agent repository
is used. The desktop Python/Rust/Tauri app cannot run as an Android APK.
The upstream protocol is the architectural reference, not a claim of desktop
binary compatibility. Pinned reference:
[openSkydive MCP documentation](https://github.com/ThinkFlowLab/openSkydive/blob/a4738ad1bc01ba22d5305ee55565b77ed58a9e69/docs/mcp.md)
and [command/event fixtures](https://github.com/ThinkFlowLab/openSkydive/blob/a4738ad1bc01ba22d5305ee55565b77ed58a9e69/protocol/fixtures.jsonl).

## Build and install without a computer

GitHub Actions builds the native Java Android debug APK, tests the deterministic
task compiler and verifies the APK signature. In the Actions tab, open a
successful **SAARTHI Android APK** run and download the **SAARTHI-Android-alpha**
artifact. Extract the ZIP on the phone and open `SAARTHI-Android-alpha.apk`.
Only install your own verified build from this repository. Android may require
your explicit consent to install an APK from the browser or file manager.
This debug signing key is for testing only and may change between CI builds;
a later APK may need a fresh install. The app requires Android 14 or later.
Do not use on enterprise-managed devices without permission.

## Current functionality (no network required)

- Choose an installed application.
- Write a small task as one command per line: `inspect`, `tap LABEL`,
  `type TEXT`, `scroll down`, `scroll up`, and `back`.
- Dry run compiles and previews the exact commands; it does not open/read apps.
- Guide shows the steps and lets the user mark each completed manually.
- Act opens the selected app and shows a visible local accessibility overlay
  asking approval for every step. It reads semantic accessibility labels,
  clicks a unique exact clickable label, sets explicit text only in a focused
  editable field, scrolls a unique scrollable control, or performs Back.
- Stop closes the task immediately. Completed changes are not undone.
- No Internet permission, network model, screen capture, root, shell execution,
  remote server, external phone-agent dependency, or data persistence. No
  broad package-visibility permission.
- There is no autonomous LLM planner or full MCP server yet. The command parser
  is intentionally constrained and rejects unknown tasks rather than faking AI.

## Device acceptance checks (required)

1. Open SAARTHI and enter `inspect` followed by `scroll down` on the next line.
   Start Dry run; verify the plan and no accessibility or target app access.
2. Read the accessibility disclosure, enable SAARTHI Phone Control using Android's
   permission UI, and select a harmless application (e.g. a test notes app).
   If Android/OEM policy prevents enabling it, stop rather than bypass it.
3. Choose Guide and confirm; the overlay should show instructions, with no
   automatic target actions.
4. Choose Act, approve an `inspect` step, then try a visible non-sensitive
   `tap LABEL` in a harmless app. Confirm the actual app result manually.
5. Switch to another app before approving; the action must be rejected. Try a
   duplicate/unknown label; nothing should be clicked. Press Stop and confirm
   the overlay closes. Disable the accessibility service after testing.

The UI tree is unreliable for some rendered or secure windows; if a control
does not expose a unique label or scroll action, use Guide. A password field,
restricted package, package mismatch, or risky label can block a step.
Restrictions are heuristic, not exhaustive; do not use with sensitive,
payment, banking, sign-in, permission, security, or messaging workflows.
No action is sent automatically. Android acceptance does NOT prove the
requested operation succeeded; inspect results manually. On-device overlay
behavior and compatibility with each phone vendor remain unverified until
the acceptance checks are performed.

## Next development gate

After the APK and local controls pass on-device tests, add a native on-device
model runtime and a constrained plan schema. A model must propose actions, never
call unchecked accessibility controls, with a clear visible consent boundary.
Choose model size by actual RAM, thermal and battery measurements; the core
must work without a paid API and must not depend on a desktop.
