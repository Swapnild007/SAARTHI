# SAARTHI offline brain (pre-Android foundation)

**Current integration entry point:** `OfflineAssistant` composes the local language and vision models, explicit user-note memory, openSkydive-adapted task lifecycle and selected-app platform. See [consolidation notes](../docs/offline-consolidation.md) for current ownership, host wiring and limitations. The Android-specific implementation is now in [android-adapter](../android-adapter/README.md). Earlier sections below document previous milestones and their original verification boundaries; they are not claims that the adapter is still absent.

No APK, Android UI, cloud inference proxy or alternate phone-agent project is
part of this branch. This portable Java 17/JNI library is the logic the future
native application can call. The first alpha APK remains in its own draft PR.

**Computer-use architectural reference:** ThinkFlowLab/openSkydive,
Apache-2.0, [handoff MCP contract](https://github.com/ThinkFlowLab/openSkydive/blob/a4738ad1bc01ba22d5305ee55565b77ed58a9e69/docs/mcp.md)
and [visible task protocol](https://github.com/ThinkFlowLab/openSkydive/blob/a4738ad1bc01ba22d5305ee55565b77ed58a9e69/protocol/fixtures.jsonl).
This is an independently authored adaptation, not the desktop binary or its
full protocol implementation.

**Numerical runtime dependency:** [llama.cpp v1.2.0](https://github.com/ggml-org/llama.cpp/tree/7b923e60af99239b876f33c192b736623ab573cf)
(MIT); source pinned at a commit, used only for matrix computation, tokenization
and sampling. It is not a competing agent framework. No external service is
required at inference time. Open model weights are a separate prerequisite.

## What exists

- Native GGUF model loader, optional SHA-256 verification, CPU inference,
  actual token sampling, chat template handling, grammar-constrained decoding,
  resource limits (256–4096 context tokens, 1–4 threads, bounded output and a
  decode deadline). Model weights are loaded once and inference creates a
  bounded context per request.
- General-purpose text response for tutoring, coding, explanations and
  planning. Generated code is only text; no code execution is implied.
- Model-driven single-step phone-use planning from an adapter's observation:
  goal + app scope + visible control IDs + accepted/manual step history.
  The model produces one proposed action. A separate validator checks that
  action against capabilities and rejects absent or sensitive targets.
- Dry, Guide, Act modes, a consumed one-time approval ticket bound to the exact
  screen snapshot, stop, stale-context rejection, finite step budget, fail
  closed on invalid model responses, and separate final user verification.
  No tool is automatically invoked by model generation.
- Opt-in, bounded persistent user-note memory. Notes are explicit input and
  remain local; ordinary screen observations and prompts are not persisted.
  Store the application state in app-private storage in the future Android app.
  Notes are not encrypted by this headless library and should not contain secrets.
- A local headless CLI and deterministic Java contract tests.
- CI builds the pinned C++ library and runs actual inference tests against two
  checksum-pinned downloads, distinct from fake-model orchestration tests.

## Models and performance

The smoke model is [stories260K.gguf](https://huggingface.co/ggml-org/tiny-llamas/blob/main/stories260K.gguf)
(1.19 MB): only validates genuine native inference/grammar, not useful
intelligence. The separate instruction test uses
[Qwen2.5-0.5B-Instruct Q4_K_M](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/blob/main/qwen2.5-0.5b-instruct-q4_k_m.gguf)
(Apache-2.0, 491 MB) and tests selecting the correct known control in a
synthetic screen, then selecting two successive controls in a stateful simulated Notes app. Both downloads are verified against the published SHA-256.

Neither weights nor a dummy model are embedded in the application. A 0.5B
model is only a starting point, not comparable to a large frontier model.
Offline inference still requires model storage, RAM, compute and electricity;
CPU thread caps are not proof of thermal safety. Test actual device performance
before choosing a larger model.

## Build and run independently (headless; CI does this)

With a Java 17 JDK, CMake, C++ toolchain and the initial dependency download:

```sh
mkdir -p out/classes
javac --release 17 -d out/classes $(find core/src core/tests -name '*.java')
java -cp out/classes io.saarthi.brain.BrainContractTest
java -cp out/classes io.saarthi.brain.SkyDiveEngineTest
cmake -S core/native -B out/native -DCMAKE_BUILD_TYPE=Release
cmake --build out/native --target saarthi_inference --parallel 2
java -Djava.library.path=out/native -cp out/classes io.saarthi.brain.CoreCli answer /absolute/path/to/instruction.gguf "Explain binary search"
```

No desktop is required from the user: GitHub Actions performs these tests.
The headless native build runs on the CI host, not a phone. The same JNI
adapter is intended to build with an Android arm64 NDK toolchain; cross
compilation and physical-device inference/performance are still separate
acceptance gates.

## Verification boundary

A synthetic model response or mock execution is not real phone control.
The model may still select a wrong action; screen text is untrusted, and
sensitive-label/package matching is heuristic, not a sandbox. The platform
adapter must provide authentic, fresh screen evidence and respect permissions.
A proposal must be explicitly approved for its exact frame; a returned receipt
states accepted/refused, not task success. A stop during inference discards
the later result; native decoding is time-bounded, not immediately interrupted
by Java stop. No unauthorized data collection, hidden execution, remote control,
or automatic risky action is part of the core.

## openSkydive task lifecycle adaptation

The portable `SkyDiveEngine` implements the single-task ownership and separate
handoff/drive concepts from upstream
[session.py](https://github.com/ThinkFlowLab/openSkydive/blob/a4738ad1bc01ba22d5305ee55565b77ed58a9e69/bridge/openskydive_bridge/session.py)
and [mcp_server.py](https://github.com/ThinkFlowLab/openSkydive/blob/a4738ad1bc01ba22d5305ee55565b77ed58a9e69/bridge/openskydive_bridge/mcp_server.py).
The Java implementation is independently authored; it is not a port of the
upstream Python SDK or an interoperable MCP server.

- Handoff: `runTask`, then `next` for each local-model proposal.
- Drive: a restricted local `Driver` exposes `begin`, `observe`, `act`,
  `finish`, `taskStatus` and `stop`. `act` accepts one typed action rather
  than Python and never dispatches. `finish` requests user verification.
- Only the trusted host holds approval, clarification, skip, pause/resume,
  verification and the platform interface. No network endpoint is exposed.
- A skipped action, declined completion or clarification can recover through a
  new observation even when screen content has not changed. A dispatch must
  invalidate the screen revision, including refused dispatches. Drive
  observations are invalidated on pause, clarification and manual review.
- The adapter must assign trustworthy revision IDs, capture the current
  selected app on each observe, reject protected screens and atomically
  recheck the expected frame at dispatch. Its callbacks must be thread-safe
  and time-bounded. Screen safety filters are heuristic, not redaction guarantees.
- Stop/pause invalidates unconsumed tickets and late model results. A dispatch
  already authorized may finish (cannot undo it); the receipt is accounted
  for, the task cannot be restarted while it is busy, and there is no silent
  retry of an uncertain outcome. Actual user-input monitoring and cancellation
  are future platform-adapter work.
- Explicitly named, uniquely matching clickable labels provide a generic lexical
  grounding hint (not a hard-coded app workflow or action authorization). The
  initial real-model multi-step run failed: Qwen 0.5B chose the wrong first
  control. The hint is an experimental correction, not proof of broad reasoning.
- The simulated Notes adapter can refuse, change revision, open an editor and
  edit text; contract tests exercise recovery and both routes. A separate
  real-model benchmark tests two successive proposals on the simulated adapter,
  never actual Android interaction.

Still to implement before the full product: validating screenshot-based visual
understanding on diverse real screens, physical Android observation and
execution adapter integration, native phone memory/thermal benchmarks,
autonomous coding workspace tools, and MCP transport/protocol interoperability.
No claims of complete openSkydive parity.


## Local screenshot intelligence (optional, no APK)
- `ScreenVision.Capture` takes actual packed RGB pixels, at most 1024 by
  1024, with a frame revision and selected package. It defensively copies
  pixels and computes the SHA-256 over dimensions and pixels. The trusted
  future Android adapter must authenticate the capture and reject protected
  screens. This library does not itself take Android screenshots.
- `LocalVisionModel` loads a checksum-pinned text GGUF and matching vision
  projector locally. The same pinned llama.cpp numerical runtime supplies
  libmtmd, with video support disabled; our JNI interface accepts only RGB
  images and text queries. It does not run a server or shell. Currently only
  non-M-RoPE vision models are enabled. No second computer-use framework.
- `SkyDiveEngine.nextWithVision` describes an authorized capture during the
  handoff planning lifecycle, then conveys the result as **untrusted**
  context to the existing planner. It cannot create a new control ID or
  bypass explicit approval; the user can pause or stop. Screen capture and
  text description are not saved by this core. A visual description may be
  wrong; image content and model predictions are not commands.
- Native language decoding has a deadline; the image embedding pass and
  initial model loading may not be immediately interruptible. Thread and
  context caps are not proof of safe temperature on a phone.
- The test model is [SmolVLM-500M-Instruct Q8_0](https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF/tree/1c289caed23f23378ec6a11cd26786ba1a51bca9)
  (436,806,912 bytes) with its F16 projector (199,468,800 bytes), Apache-2.0.
  Approximately 636 MB decimal / 607 MiB of downloads, separate from the
  native library and other language model weights. Not a RAM estimate.
- CI builds the optional JNI path and runs the real model with no network
  namespace connectivity after initial dependency/model download. The
  contrastive benchmark renders four UI screenshots into RGB buffers, varies
  button color and text independently, and asks identical questions. No accessibility controls or
  precomputed OCR results are passed. This is a narrow capability test, not
  a general screenshot benchmark.
- Build with `cmake -S core/native -B out/native-vision -DSAARTHI_BUILD_VISION=ON -DCMAKE_BUILD_TYPE=Release`
  then `cmake --build out/native-vision --target saarthi_inference --parallel 2`.
  Java production core has no java.awt dependency; the test renderer uses
  Java AWT on GitHub's Linux host only.
- Still pending: physical phone capture, latency, thermal and memory
  evidence, robust OCR on real screens, pixel-coordinate grounding and
  visual-only action proposal/verification. No automatic pixel clicks.


## Focused visual grounding (no coordinate dispatch)
- The `VisualGrounding` module crops the actual RGB screenshot into up to six
  disjoint candidate regions. A local vision model answers the identical
  focused question for each crop, with a restricted caller-supplied category
  vocabulary and UNKNOWN. Unique target selection requires exactly one
  match and **all other crops classified**; duplicates, missing targets and
  uncertain labels abstain. This is a bounded visual search technique, not
  unrestricted model-generated bounding boxes or general object detection.
- Candidate pixel bounds can be supplied by an authorized host or a
  deterministic grid. The matched region is tied to the exact frame, full
  capture digest and dimensions; the coarse region alone is not a tap point.
  The trusted adapter's complete clickable/sensitive control geometry is
  used to resolve one fully contained safe control. Overlapping or partial
  controls reject. The center is computed from that observed rectangle, with
  a separate explicit viewport transform for resized images and insets.
- `SkyDiveEngine.nextGroundedClick` is a focused handoff lookup; it returns
  a typed CLICK control-ID proposal and preview, or ASK. It does not expose
  coordinate actions or let the model invoke the platform. Ordinary
  approval cannot consume a grounded ticket. `allowGrounded` requires
  a fresh exact frame, screenshot digest, complete matching control geometry,
  Act mode and an explicit one-use approval. The trusted `GroundedPlatform`
  adapter must atomically recheck the evidence immediately before executing
  the already-approved typed ID action. No Android adapter is implemented
  here; the test adapter changes only in-memory state.
- Cancellation is checked between region inferences; total grounding budget
  is checked between calls (90 seconds), not a hard native cancellation
  guarantee. No pixel captures are persisted by this core.
- The offline CI real benchmark renders two unlabeled controls in four
  synthetic screen layouts with identical button colors. Text changes
  position; duplicate and absent targets are distinct cases. The actual
  SmolVLM model sees only cropped RGB inputs and the same classification
  question, never the control IDs or geometry. A simulated adapter can
  dispatch the typed control ID only after review and revalidation. The
  fixture checks location and abstentions, not real-world Android performance.
- Remaining: more varied real screen benchmarks, small/low-contrast text,
  icon and arbitrary target recognition, dense or overlapping controls,
  Android screenshot/geometry adapter and device performance, actual
  accessibility integration and real-device task verification. For frames
  without verified control geometry the match is visual guidance only.
