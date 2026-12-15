# SAARTHI — Krishna-inspired clean foundation

Original product name. Fresh source tree; no old application modules, database or account setup. The design follows the approved peacock-blue, emerald, gold and Krishna-inspired vision, using original vector artwork for this initial implementation. Mobile-first, same-origin frontend and API.

## Start
Python 3.12, install requirements.txt, set OPENROUTER_API_KEY in the server environment (never in source or browser), run uvicorn app:app --reload. On existing preview the server may use the legacy scope-specific free-route secret solely for compatibility. Do not enable paid billing or top-ups. Requests explicitly specify the free router and zero price limits.

## Functional scope
Real server-side conversational API; chat, planning, research reasoning (not live web), code assistance (not execution), local conversations, explicit memories, project notes, copy/export/clear, responsive navigation. No fabricated answers or cloud tools. A configured key is not proof of successful inference. Local data stays in the browser except message context and opted-in saved memories sent to the provider; notes are sent only if you choose Discuss with AI.

## Deployment and limits
Vercel FastAPI root entrypoint. No database, no sign-in, no user API key prompt. Public text-only endpoint can consume shared free quota; in-process throttling is not a durable quota. No private owner data accessible through the API. External free availability is not guaranteed. Do not promote before browser and live provider checks.

## Tests
python -m unittest discover -s tests -v; node --check assets/app.js.

## Frontend phase 3
Self-hosted OFL Cormorant Garamond and Manrope, adjustable motion and reading size, local command centre, offline arithmetic and local search/plan/context commands, language and response style preferences and browser speech synthesis. No API or backend source changes. The local engine is deterministic, not a trained model. Language preferences are passed in the existing chat message. Local commands are excluded from automatic AI conversation context. Browser voices may use device or browser services. License files are in assets/fonts.

## Cognitive foundation
BODH is a narrow rule-based intent recognizer, not a trained model. SMRITI indexes local memories, plans, projects and user-authored facts with lexical retrieval and visible relationship evidence. Knowledge records are not verified facts or automatically uploaded. No backend/API changes.

## Viśvarūpa · Wisdom Engine
The Krishna-inspired chat now supports direct, model-independent scripture retrieval. Use `/wisdom` for the guide, `/verse bg:2.47` (or `Bhagavad Gita 2:47`), `/wisdom dharma`, `/entity Krishna`, `/concept Atman`, `/karma Karna curse`, `/sutra Arjuna | Shiva`. Requests use a fixed public MCP endpoint with discovery, contract checking, bounded response and timeout. Only the query arguments are sent, not conversation history, memories or credentials. Results are upstream evidence, not model interpretation. Other chat requests retain existing provider behavior. Source: Viśvarūpa (graph data CC BY 4.0). No additional paid dependency or API key.

## Visvarupa senses foundation
SHRAVAN: browser speech recognition with stop, permission/error handling and reviewed transcript. VAANI: existing browser speech output. DRISHTI: explicit UTF-8 file selection, local review, and draft insertion; no automatic upload, no PDF/image understanding yet. GHRAAN: manual runtime and device diagnostics in Settings (not continuous monitoring). KARMA: confirmed local /plan and /project actions, no external writes. BODH and SMRITI retain their existing local intent/context functions. Wisdom retrieval remains separate from model reasoning. No new dependencies or mandatory cost. Browser QA checks animation progress without unsafe-eval. General model requires configured free provider; no live inference claim.

## Cinematic identity
The home is a single layered Krishna-inspired editorial stage, with an original geometric celestial-ring asset, architectural framing, existing portrait and motion controls, and a spacious two-row conversation composer. The composer displays the existing live app status, not a simulated intelligence indicator. Conversation identity, navigation and workspace surfaces use the same visual system. No new menu, duplicate home capabilities, backend dependency, or external artwork service. Browser QA checks the new structure and retains the existing accessibility and motion tests.

## Viśvarūpa visual system
All existing AI screens share the midnight blue, antique gold and luminous ivory design system. Each workspace has a distinct purpose-led cinematic header, consistent controls, surfaces and accessible focus states. The supplied reference picture is not yet embedded; the original local portrait and celestial geometry remain in use. No new network dependencies, new navigation items or backend changes. Browser smoke tests cover the shared theme on all seven secondary workspaces.

## UX reference refinement
See [design reference register](docs/design-reference-register.md). The conversation composer stays reachable while reading, primary composer buttons use 48 CSS pixel touch targets, and the scene transitions respect motion settings. A jump-to-latest-message control appears when needed. No additional runtime dependencies.

## Product UX acceptance revision
Locally hosted, OFL-licensed Noto Sans Devanagari; compact home composition; full navigation flow; assistant identity; returning-user welcome bypass; persistent unsent drafts and honest provider availability feedback. Settings supports private local JPG/PNG/WebP artwork selection and reset. This is an alternative to the unembedded supplied artwork. No external image uploads. The general AI provider still requires configuration.

## Conversation-first revision
The empty chat removes the redundant banner and duplicate status displays. A compact portrait, one prompt, at most two relevant starter actions, and a single connection status lead to the composer. The status opens diagnostic details. Local artwork also applies to chat presence. Tests use a valid generated PNG and cover the empty chat layout.

## BODH 1.0 — bounded intelligence core

The chat now requests NDJSON events from /api/chat. The legacy JSON contract remains for existing consumers. BODH classifies explicit intent, retrieves public Wikipedia evidence only for Research mode, selects eligible routes, streams text, validates terminal markers and cost metadata, and falls back only before any text has been emitted. No model-generated tool execution is allowed. Viśvarūpa remains a separate read-only route. Planning is a deterministic high-level workflow, not hidden chain of thought. No unbounded retries.

OpenRouter uses openrouter/free plus zero prompt/completion max_price. Groq and Gemini require confirmation that billing is disabled, since catalog access cannot verify account tier. Server deployment keys: OPENROUTER_API_KEY (legacy route setting also supported), GROQ_API_KEY plus SAARTHI_GROQ_FREE_ACCOUNT=1, GEMINI_API_KEY plus SAARTHI_GEMINI_FREE_ACCOUNT=1. Do not enable direct routes for billing-enabled accounts. On a public deployment, use access protection before configuring shared server keys. In Settings, add session keys or optionally encrypt them locally with AES-GCM/PBKDF2 and a passphrase (unlock after reload). Keys are sent in HTTPS request bodies only to the same-origin backend and forwarded only to their named fixed provider. No raw keys in logs, export, chat history or plaintext browser storage. Session and vault clearing is explicit. Provider routing preferences persist separately. Catalog checks verify access, not inference or billing. Free quotas are finite. Live credentials must be configured and tested before claiming production readiness.

## Celestial Midnight Glass

The visual system is an additive, locally hosted layer: assets/celestial-tokens.css defines the palette and surface tokens; assets/celestial-glass.css implements the atmospheric canvas, unframed hero, two-column workspace bento, living core, shared composer, floating navigation and glass surfaces; assets/celestial.js binds only presentation changes to the existing routes and status. assets/celestial-grain.svg supplies the static 2.5% grain. No provider, data, tool or memory schema is changed. Home cards call the same nav() as the drawer. The provider notice can be dismissed for the session and Settings remains reachable via the existing status. Custom artwork selection remains supported; the bundled artwork is unchanged. CSS animations respect device and application motion preferences. On unsupported backdrop-filter browsers, dense surfaces provide a readable fallback. No new libraries or network assets. Actual frame rate depends on device and browser; automated tests are not a 60fps guarantee.

## Unified experience
Three primary destinations (Chat, Workspace, Settings), one responsive navigation element, and a conversation-only sidebar. Chat is the default; the legacy Home navigation aliases a new Chat. Primary Chat resumes the active conversation. Projects, Plans and Code use a shared contextual selector; Memory and Knowledge are subordinate to Settings; reference lookup is in the composer tool menu. All existing local records and API routes are retained. Optional pinned thread metadata is backward compatible. No migration of provider keys or local data. The cinematic artwork is retained in onboarding and the Living Core, not a separate Home page.

## Liquid Porcelain / Titanium Noir
The approved generated brand artwork is integrated as assets/brand-emblem.webp, a cropped, resized and compressed extract of the supplied poster (not a substitute drawing). It is used in the favicon, onboarding, brand header, conversation welcome, and response identity. The poster's full decorative background and embedded text are intentionally not used in the app UI; the brand name is accessible live text. Theme selection persists separately in localStorage with Light, Dark and System choices. The original AI, state, routes, tools and encrypted key vault are unchanged. Custom artwork remains optional and reset restores the new emblem. No added runtime dependencies. The legacy visual layers remain as layout foundations; porcelain.css is the final presentation layer.

## SMRITI RAG foundation
RAG is retrieval-augmented generation, not training model weights. Under Settings → Memory → Knowledge desk, import/review a trusted UTF-8 reference (.txt/.md/.csv/.json), explicitly approve it for sharing, and enable RAG. The library is stored in the existing local data backup (20 documents, 100k characters each, 500k total), not in a hosted database. The browser chunks text (1,000 characters, 120 overlap), builds an in-memory BM25 index over approved sources, and sends up to five matched excerpts only for ordinary chat requests. A local /kb command and retrieval tester work offline. The backend adds evidence as untrusted data, attaches source markers and reports unknown or absent citation markers. It does not verify factual entailment. No automatic corpus collection, embeddings, vector search, cross-device sync, PDF/XLSX extraction or fine-tuning. Source deletion affects future retrieval only; chat history/backups may retain excerpts. Provider processing remains subject to its privacy terms. No new dependency or mandatory paid service. Live inference requires credentials.

## Offline knowledge edition
Fourteen original starter reference guides ship with the app, separately from private documents. /kb searches both collections without provider requests; offline chat automatically returns retrieved excerpts when the browser reports no network, and /offline on enforces local-only chat even online. Unapproved personal material can be searched locally but is never included in cloud RAG context; the original consent-gated cloud retrieval remains unchanged. Identity questions are answered deterministically. No local LLM or fine-tuning. A same-origin service worker precaches only the public application shell and assets; API calls, credentials, conversation data and private documents are not cached by the worker. Open the same deployment address once online and confirm offline readiness. Browser storage eviction or a different origin can remove access. Each shell release must update its cache version and manifest. Starter notes are introductory, not comprehensive or a substitute for current sources. No additional paid dependencies.
