# SAARTHI Vision Lab — permission-free phone test

The 21 KB compressed alpha was an accessibility controller, not the offline vision model.
Google Play Protect blocked its sideload because accessibility is a sensitive capability.
This is a **different, intentionally reduced test application**: no AccessibilityService, overlay,
MediaProjection, device-wide input, network permission or background service. The package
`io.saarthi.visionlab` does not replace or activate the earlier controller. Keep Play Protect enabled;
if this build is also blocked, stop and report its exact warning. A signed debug APK is a test
artifact, not verified distribution or a production release.

## Install on the OPPO Find X9 (Android 14+, arm64)
1. Open the successful **SAARTHI permission-free Vision Lab APK** Actions run. Download the
   `SAARTHI-Vision-Lab` artifact, extract it, and open `SAARTHI-Vision-Lab.apk`. The ZIP
   includes its SHA-256. No desktop needed. The APK includes the existing compiled native
   llama.cpp vision runtime; the weights are separate, not fake data or a cloud endpoint.
2. Download the following two **exact** Apache-2.0 files using your browser:
   - [SmolVLM-500M-Instruct-Q8_0.gguf (436,806,912 bytes)](https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF/resolve/1c289caed23f23378ec6a11cd26786ba1a51bca9/SmolVLM-500M-Instruct-Q8_0.gguf)
   - [mmproj-SmolVLM-500M-Instruct-f16.gguf (199,468,800 bytes)](https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF/resolve/1c289caed23f23378ec6a11cd26786ba1a51bca9/mmproj-SmolVLM-500M-Instruct-f16.gguf)
3. Import each through its corresponding button. The files are checked by exact SHA-256
   and size, and copied into the app's private storage. Available storage during import
   should be approximately 1.3 GB plus APK/OS headroom. Delete the original downloads only
   after successful import if desired. The app never downloads or uploads data.
4. Turn on airplane mode for the test. Tap **Find OPEN from pixels**; wait for a result.
   Review the suggested upper/lower control. Approve only if it is correct. A green outline
   reflects a state change inside the test application, never a device-wide tap.
5. Use **Next test layout**, repeat. The four layouts contain OPEN/CLOSE, CLOSE/OPEN,
   OPEN/OPEN and CLOSE/CLOSE. Correct outcomes are upper, lower, ambiguous (no action),
   and not found (no action). Unknown results are permitted and must not dispatch.
6. Optionally use **Choose image and describe offline** to read a non-sensitive screenshot.
   The selected picture is displayed and read locally, not stored by this app.
7. Record install result, model import result, each layout result, timing and temperature
   observations. Stop or leave the app if it becomes warm. The app refuses new inference
   when Android reports moderate-or-higher thermal status; it checks again between crop
   calls. Native loading/decoding may take time to stop. Two CPU threads, one operation
   at a time; model is unloaded after the read. Thermal and battery results are not guaranteed.

## Implementation and test boundaries
The focused visual test uses the existing independently authored openSkydive-inspired
`OfflineAssistant`, `SkyDiveEngine`, `ScreenVision`, `VisualGrounding` and JNI runtime from the
canonical offline core. A real Android Canvas renders the test screen; the exact displayed
bitmap's pixels are the inference input. No button labels are passed through the control map.
Only the two bounded fixture controls are available; the core rechecks reviewed pixels and
geometry before one explicit approval. The selected screenshot route is read-only and has no
action mapping. No text LLM, no upstream MCP server, no whole-device execution. The fixed
test fixture is deliberately narrow, not a general computer-use capability.

CI verifies Java contracts (fake classification), the real ARM64 library, APK signature,
alignment, and zero declared permissions/background components. It does not verify Play
Protect acceptance, device inference accuracy or actual physical Android operation. The
prior core CI tested real SmolVLM on generated layouts on Linux; this app is the next
phone acceptance gate. Do not mark production ready until the device test succeeds.
