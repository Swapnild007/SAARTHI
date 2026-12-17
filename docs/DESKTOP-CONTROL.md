# SAARTHI Desktop Control
SAARTHI now has an optional local-only computer-use companion. It uses the
independent, Apache-2.0 [ThinkFlowLab/openSkydive](https://github.com/ThinkFlowLab/openSkydive)
desktop agent via its documented MCP handoff interface. It is not OpenAI
Skydive, a fork of the proprietary product, or a bundled model.

## Architecture
The hosted SAARTHI menu opens a separate browser tab. The companion runs at
`http://127.0.0.1:8765/` on the same desktop. It starts the locally installed
openSkydive MCP executable over stdio, discovers the handoff tools, and uses
`run_task` (with `wait=false`), `task_status`, and `stop`. One persistent MCP
session tracks the running task. openSkydive itself performs the desktop work
through its visible overlay. No raw Python execution tool, screenshot transport,
cloud proxy, remote desktop listener, or voice feature is added to SAARTHI.

SAARTHI's hosted chat, Vercel API, existing remote MCP runtime, and RAG configuration
are unchanged. The companion is deliberately not an automated chat-model tool.

## Install and connect

1. Review the [upstream source and releases](https://github.com/ThinkFlowLab/openSkydive/releases).
   Install the desktop version appropriate for your computer: Windows x64,
   macOS 14+ Apple silicon, or Linux x64 with an X11 session. Upstream installers
   may be unsigned; verify the source and build provenance before trusting one.
2. Open openSkydive. In **Settings → Models**, select Ollama or LM Studio on the
   same machine and a compatible downloaded model. A model that supports its
   computer-use needs is required. Make sure local inference works before
   proceeding. Hardware and RAM requirements vary by model.
3. In openSkydive **Settings → Privacy and safety**, enable **Let other agents
   use openSkydive (MCP)**, and enable **Ask before every click or keystroke**.
   Disable update checks in Settings → Updates if you require offline operation.
   Use text only. Do not choose a hosted provider if you need offline processing.
4. In a local checkout of SAARTHI, use Python 3.12 and run:

   ```sh
   python -m venv .venv
   ```

   Windows PowerShell:

   ```powershell
   .venv\Scripts\python.exe -m pip install -r requirements-desktop.txt
   .venv\Scripts\python.exe -m backend.desktop_control
   ```

   macOS/Linux:

   ```sh
   .venv/bin/python -m pip install -r requirements-desktop.txt
   .venv/bin/python -m backend.desktop_control
   ```

   Python packages, model weights and desktop installation need an initial
   download. Once installed, the integration requires no cloud service.
5. In SAARTHI open the menu → **Desktop Control → Open local panel**, or navigate
   directly to http://127.0.0.1:8765/. Click **Refresh status**. If the executable
   is installed in a different location, pass `--command "/absolute/path/to/openskydive"`
   when launching the companion. For an upstream source checkout use
   `--checkout --command "/absolute/path/to/bridge/.venv/bin/openskydive-mcp"`
   (Windows: the corresponding executable under `bridge\.venv\Scripts`).

## First smoke test on your own desktop

Open an empty unsaved text editor with no sensitive information. Enter:
"Plan how to type Hello from SAARTHI into this empty document."
Start a **Dry run** and inspect each proposed step in the overlay. Then try
**Guide** mode. For **Act**, enable the upstream per-click approval setting,
check the confirmation in the local panel, and explicitly start the task.
Verify what happened in the editor. Test the Stop button and Esc Esc.
Do not use real financial, workplace, password, or production-system data
for initial testing.

## Safety, cost and support

- The service binds only to 127.0.0.1, rejects foreign hosts and origins, requires
  a per-process local session token, disables framing, and does not expose
  the desktop commands in the public backend or to the hosted LLM. Never expose
  this service using a tunnel or reverse proxy.
- Dry run is the default. Act needs local confirmation, but this does not
  independently verify the upstream per-click setting. Upstream risk detection
  alone is best-effort; keep per-click approval enabled. Stop does not undo
  changes. Close the companion and disable MCP when not needed.
- The local panel avoids sending recordings/screenshots to SAARTHI. openSkydive
  can still send screenshots and accessibility content to its selected model.
  Select a locally hosted model and use no external connections for private
  operation.
- No mandatory subscription or paid cloud service is introduced. Hardware,
  electricity and initial downloads are not free. Local models vary in capability.
- Native Android/iOS control is not supported. A mobile browser cannot control
  another computer via the loopback URL.
- Tested against an actual local MCP stdio fixture implementing the upstream
  handoff schema. A real desktop, upstream release, local vision model, operating
  system permissions, and application workflows require the on-device smoke
  test above. Upstream is an alpha project; its UI demonstrations are scripted.
- Reviewed upstream contract:
  [docs/mcp.md at a4738ad](https://github.com/ThinkFlowLab/openSkydive/blob/a4738ad1bc01ba22d5305ee55565b77ed58a9e69/docs/mcp.md),
  [MCP server source](https://github.com/ThinkFlowLab/openSkydive/blob/a4738ad1bc01ba22d5305ee55565b77ed58a9e69/bridge/openskydive_bridge/mcp_server.py).
