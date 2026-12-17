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
synthetic screen. Both downloads are verified against the published SHA-256.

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

Still to implement before the full product: robust multi-step real screen
benchmarks, Android native cross-build/device benchmarks, multimodal screenshot
reading with an actual vision-language model, authorized platform tools and
MCP lifecycle/transport integration. No claims of complete openSkydive parity.
