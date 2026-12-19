# SAARTHI headless consolidation — phase 1

The canonical development branch is `feature/offline-brain-core` (draft PR #40). Keep the existing `main` and other draft branches intact until integration/acceptance review. No new app, APK, network service, competing computer-use framework, paid API or model download is required for the contract tests.

## Ownership map

| Capability | Canonical implementation | Remaining migration |
| --- | --- | --- |
| Local text inference | LocalGgufModel / LanguageModel | Device profiling, model installation |
| Pixel understanding | LocalVisionModel / ScreenVision / VisualGrounding | Diverse real screenshots, visual accuracy |
| Task lifecycle | SkyDiveEngine / PhoneBrain | Real host/device acceptance, interoperable MCP transport |
| Android observation and dispatch | AndroidSessionAdapter / AndroidAccessibilityGateway | Explicit Android service host, device verification |
| User notes | NoteMemory, accessed through OfflineAssistant | Encrypted storage and knowledge-pack/RAG integration |
| Unified host-facing coordination | OfflineAssistant | Host UI and advanced assistant capabilities |

The earlier Android APK (#39) and desktop MCP (#38) are separate historical prototypes, not additional runtime dependencies. Older browser BODH (#36), SMRITI (#33–35), YANTRA (#37) and UI branches contain experiments; they are not merged into this portable core and should not be treated as completed native functionality. Port approved behaviors selectively with tests rather than merging competing controllers or introducing another computer-use framework.

## Trusted host contract

Construct `OfflineAssistant` with suppliers of local checksummed language and vision models, an explicit app-private `NoteMemory` and a trusted factory returning a fresh selected-app `TaskPlatform`. The Android adapter implements that interface; its gateway must be bound to the connected service, selected package and event/revocation lifecycle. Suppliers transfer ownership of each fresh model to the assistant; do not share model handles with other concurrent callers.

- Ordinary `answer(question, null)` does not read memory and cannot access the platform. Pass a nonblank explicit reference query only when the user requests note lookup. `remember`, `recall` and `clearNotes` are deliberate operations. Memory matches simple substrings, not semantic RAG. No prompts, screenshots or task traces are silently persisted. NoteMemory is not encrypted by the portable core.
- The local language and vision model factories load only on first use. Serial admission prevents overlapping local inference/observation/dispatch. Explicit `unloadModels` releases both models when no task or operation is active; future requests can reload them. Models may remain resident together after first use. No device memory, battery, or thermal guarantee is implied.
- `beginTask` needs an explicit selected package, goal, mode (Dry/Guide/Act) and route (handoff/drive). No other task, chat, memory write or model unload may run until the terminal task is released. Handoff uses `next`, `nextVisual` or `nextGrounded`. The new integrated visual path reads one coherent trusted observation internally instead of asking the host for detached pixels. Drive uses `observeDrive` and `proposeDrive`. No raw shell, Python, or coordinate gesture interface.
- Only the trusted host may call `approve` or `approveGrounded` with the reviewed one-time ticket; approval stays in the existing engine. Guide/Dry cannot dispatch. Grounded approval requires unchanged fresh pixels and geometry. The user still verifies completion; an accepted receipt is not proof of task success.
- `stop` remains available during in-flight task inference and immediately revokes the task's platform. Late model proposals are discarded. Platform close must be fast and safe during ongoing capture/dispatch. The native model itself is not immediately interruptible in every stage, and Android may already have received an action. Stop and wait for the operation to unwind, then `releaseTask`; do not open a new app scope or free native handles while an operation is active. `close` rejects while work is in flight (including a plain answer); callers must wait. The core does not provide immediate cancellation of a plain answer.
- No external agent endpoint, hidden execution, service registration, or persistent background processing. The future host must retain control of user consent and permission revocation.

## Verification

`OfflineAssistantTest` exercises lazy model ownership, memory consent, single-operation admission, app isolation, visual and drive routes, approval, idle model unload/reload, explicit scope revocation while inference is blocked, late-result rejection, release and teardown using fake models and OS. The real Qwen two-step and SmolVLM four-layout tests use the unified interface with real model inference but simulated adapter actions. Their accuracy scope remains narrow. Android CI packages only the AAR and verifies the unified class is included.

The next development gate is richer real-world visual understanding and measured device resource usage, followed by integration of native knowledge retrieval and coding tools. Do not mark this phase as production release or assert physical Android control.

## Android operator acceptance gate (after Vision Lab)

The permission-free Vision Lab launched on the user's OPPO Find X9, but it is not the
requested Android computer-use functionality. The separate `android-operator` host
keeps the same canonical `SkyDiveEngine` lifecycle and dispatches supported, real Android
intent capabilities (app launch, note editor, calendar draft, and a user-selected text
document). No large model download is needed to validate this boundary. It does not
implement full upstream desktop/MCP parity, arbitrary screen automation, or unrestricted
Accessibility. The earlier app and vision test remain distinct; only the operator is the
current phone execution acceptance gate. See [operator instructions](../android-operator/README.md).
