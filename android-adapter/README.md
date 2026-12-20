# SAARTHI: Android observation and execution adapter

A headless Android library for the existing openSkydive-adapted offline brain, not an Android application. It compiles against Android 15 (API 35) and requires Android 14 (API 34) or later. The Android library includes the portable Java core; the previously built ARM64 llama.cpp native library and verified local model weights remain separate. No new agent framework, cloud service, or runtime network dependency is introduced.

## What is implemented

- `AndroidAccessibilityGateway`: reads a bounded accessibility tree of the single selected, focused, active application window on the default display. Uses the Android API 34 window-specific screenshot API (`takeScreenshotOfWindow`), not display capture. Any screenshot denial (including secure windows) stops the operation; there is no fallback.
- `AndroidSessionAdapter`: obtains a coherent window/tree and pixel snapshot, maps window-local accessibility bounds into the bounded RGB image, and exposes the portable `SkyDiveEngine.GroundedPlatform` contract. The brain can classify the actual pixels within observed controls and propose a unique visual target for user review.
- A reviewed target is bound to its window, observed tree/order/geometry, screenshot digest and dispatch revision. Fresh screen evidence is mandatory before dispatch. A mere accessibility event does not by itself change a reviewed content identity, but any changed epoch during acquisition or dispatch is rejected.
- Only advertised local node click, text replacement and explicit upward/downward scroll are implemented. No global back, coordinate gestures, arbitrary input injection, background polling, cross-window actions, or automatic approval. Text replacement uses Android's `ACTION_SET_TEXT`, not simulated keystrokes.
- A closed session cannot initiate further work. No screenshots or event text are logged or written to disk by the adapter. Screenshot buffers are bounded and hardware buffers/bitmaps are released.

## Future host integration (not yet built)

The AAR has no service, activity, receiver, provider, or permission in its manifest. The future host must explicitly declare its own accessibility service with the Android-required binding permission and metadata referencing the provided `@xml/saarthi_adapter_capabilities`, explain its purpose to the user, and let the user enable it through Android Settings. The service must never enable itself.

After the user starts a task and explicitly selects an allowed application, construct one gateway from the connected service and selected package, then construct an adapter from that gateway and package. Pass the adapter into the existing brain engine, and use only the brain's review/approval lifecycle for actions. The gateway/adapter are trusted local implementation boundaries, not public command endpoints; do not expose them to arbitrary model output or direct external requests.

Forward every accessibility event to the active gateway's `onAccessibilityEvent` method (event contents are ignored). Run observe, inference and execution on a worker thread. On user stop, service interrupt/disconnection, app selection change or host shutdown, immediately stop the engine and close the adapter/gateway; start a new session for another app. Actions only occur in an explicitly requested task. User approval of a grounded click must use the engine's dedicated grounded approval path, never the ordinary action approval path.

## Verification and limitations

The portable contract suite uses a fake OS gateway to test window/pixel consistency, protected and foreign windows, safe action types, fresh approval, stale evidence rejection, replay, and revocation. The SDK build checks real Android API compatibility and packages a library, not an APK or device test. See the workflow logs for results.

This is intentionally conservative. Sensitive/password nodes, incomplete or excessive trees, magnification, screen locks, overlapping windows (including keyboard or overlay), unknown geometry and screenshot refusal are rejected. Strict full-window pixel matching may require a new review even after harmless animation. Android does not offer an atomic screenshot-plus-action transaction; root/node refresh and epoch checks narrow but cannot eliminate cross-process races, and an action already handed to Android cannot be recalled. Package/label restrictions and Android sensitivity flags do not identify every private field; the future host must let the user choose only a suitable app and avoid private screens. The adapter does not guarantee arbitrary visual understanding or locate controls absent from the accessible tree.

Physical-device tests are still required, including screenshot dimensions, rotation, view bounds, permission revoke, keyboard/overlays, secure-window denial, model memory/thermal behavior, and review approval in a real host. No user-facing app or installable APK is created by this milestone.

Android reference: [window screenshot API](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#takeScreenshotOfWindow(int,java.util.concurrent.Executor,android.accessibilityservice.AccessibilityService.TakeScreenshotCallback)), [accessibility node geometry and actions](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo).


## Unified host entry point

Use `OfflineAssistant` (portable core) as the trusted host composition root rather than running independent chat and action controllers. Supply a local model factory for each model, app-private `NoteMemory`, and a platform factory that constructs a new `AndroidSessionAdapter` from the explicitly connected service and selected package. The adapter implements `OfflineAssistant.TaskPlatform`. Keep the gateway reference for accessibility-event forwarding; never expose the platform factory to model output. Stop and release one task before starting another, and release model resources only when idle. See [integration notes](../docs/offline-consolidation.md).
