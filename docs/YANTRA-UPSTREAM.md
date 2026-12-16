# YANTRA: upstream adoption and acceptance

## AndroidHarness evaluation
Reviewed upstream at commit [2fa9aa7f876a581df579b766f745e834241c54e9](https://github.com/Sanuu7/AndroidHarness/tree/2fa9aa7f876a581df579b766f745e834241c54e9); license is MIT, copyright 2026 Sanuu7 (notice retained in third-party/AndroidHarness-LICENSE.txt).

- Directly inspected the [agent execution engine](https://github.com/Sanuu7/AndroidHarness/blob/2fa9aa7f876a581df579b766f745e834241c54e9/repowiki/14-agent-execution-engine.md), [tool registry](https://github.com/Sanuu7/AndroidHarness/blob/2fa9aa7f876a581df579b766f745e834241c54e9/app/src/main/java/com/androidharness/app/tools/Tool.kt), [workspace filesystem](https://github.com/Sanuu7/AndroidHarness/blob/2fa9aa7f876a581df579b766f745e834241c54e9/app/src/main/java/com/androidharness/app/workspace/WorkspaceFs.kt), and [FuzzyEdit](https://github.com/Sanuu7/AndroidHarness/blob/2fa9aa7f876a581df579b766f745e834241c54e9/app/src/main/java/com/androidharness/app/tools/FuzzyEdit.kt).
- Ported the exact-match replacement mechanism (not fuzzy or replace-all) to JavaScript with narrower selection scope and immutable review/undo snapshots. The original native runtime is not embedded.
- Its complete tool registry relies on Kotlin, Android workspace storage abstractions and native services; it is not a JavaScript browser SDK. The shell, privileged device access, provider, speech, remote-control, and plugin systems are not suitable for wholesale inclusion.
- Browser path: existing WebLLM worker + resource policy + validated editor writes. No new runtime library or recurring service fee.

## Native companion boundary (next, not shipped)
Evaluate a separately built Android module reusing upstream workspace-specific file tools, app-UID Linux environment, and model-provider/agent interfaces. Pin the source commit and transitive dependencies; audit the runtime build and actual offline model before distribution. Exclude ADB, root, Shizuku, device owner operations, speech, audio/video, and cloud defaults. No unrestricted filesystem or shell endpoint exposed to the browser. Prefer app-private project storage and explicit user file access. Do not fetch/install packages during an offline run; stage dependencies intentionally when connected. Use bounded tool rounds, explicit approval for writes and command execution, local logs, checkpoints, and measured build/test results. Android thermal status and battery observations are native device acceptance checks, not claims based on browser timing.

## Acceptance gates
1. Browser deterministic edit validation and fixture: exact/unique replacement, reject malformed JSON, review, undo, stale change protection, no cloud chat request, cooldown and cancellation.
2. Real physical WebGPU model: install once, disconnect, produce valid JSON for a representative coding task, apply/undo; record actual duration and battery/thermal impact. The current Qwen 0.5B is not certified as an agent.
3. Native proof: build a reproducible APK with only the scoped tool set; test airplane-mode generation + workspace read/write + Python or Node tests on an arm64 device.
4. Expand to multi-file retrieval, bounded iterative tool calls, verification and local Git; only after measured reliability. Remote push or web requests require explicit connectivity.

### Terminal companion update
The optional Termux/Linux companion now supports bounded repair loops, exact multi-file edits, Git patch review, and approved Python or Node tests. See [the setup guide](../assets/yantra-guide.txt). This path uses the local llama.cpp server directly. It does not embed AndroidHarness's Kotlin runtime. The native APK and hardware acceptance gates above remain open.
