# SAARTHI offline brain (pre-Android foundation)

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

Still to implement before the full product: actual screenshot-based visual
understanding using a vision-language model, physical Android observation and
execution adapter integration, native phone memory/thermal benchmarks,
autonomous coding workspace tools, and MCP transport/protocol interoperability.
No claims of complete openSkydive parity.
