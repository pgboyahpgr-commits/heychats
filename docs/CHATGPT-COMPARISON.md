# HeyChats vs ChatGPT — capability comparison and gap tracker

Checked: 2 December 2026. ChatGPT details come from OpenAI's own help/learn pages
(<https://help.openai.com/en/articles/9260256-chatgpt-capabilities-overview>,
<https://learn.chatgpt.com/docs/use-chatgpt>, <https://chatgpt.com/work>).

> **About "2027"**
> OpenAI has announced **no 2027 ChatGPT features**. GPT‑7 is unnamed and unannounced; the only
> firm 2027 item is the delayed OpenAI/Jony Ive consumer device. Anything labelled 2027 below is a
> forecast, not a commitment.

---

## 1. The two products

| | HeyChats | ChatGPT (late 2026) |
|---|---|---|
| Model | 0.6B–4B local `.litertlm` / `.task` | GPT‑6 Luna / 6.1 Terra / 6.2 Sol / 6.2 Astra |
| Context | 2k–8k tokens, adjustable | ~1.05M tokens, 128k output |
| Compute | Phone CPU / GPU / NPU | OpenAI datacenters |
| Cost | Free | Free tier + paid plans (ads on free) |
| Account | None | Required |
| Privacy | Data stays on the device | Cloud, memory/history on by default |
| Offline | Yes (except web search) | No |

---

## 2. ChatGPT 2026 capability inventory

**Chat**
- GPT‑6 family with per-plan model picker; ~1.05M-token context
- Intelligent UI: answers can mix text, charts, buttons, forms, interactive diagrams
- Inline writing and code blocks (replaced Canvas)
- Temporary chat that is not saved to history or memory
- Memory: saved memories + reference chat history (two controls)
- Custom instructions
- Projects: persistent workspaces, files, project instructions, partitioned memory

**Research**
- ChatGPT Search (indexed web)
- Deep Research: editable research plan, many sources, cited report, can mix uploads and apps
- Browser + Computer Use (desktop), browser extension
- File and audio uploads, transcription, document Q&A

**Agents and automation**
- ChatGPT Work: goal → finished doc / deck / spreadsheet / PDF / site
- Codex coding agent (repos, tests, PR review)
- Dots / workspace agents: shareable, schedulable, API-triggered
- Scheduled tasks, including event triggers (Gmail, Slack, GitHub PR)
- Subagents for parallel work; Skills for reusable workflows

**Creation**
- Image generation and natural-language image editing (GPT Image)
- Interactive visualisations
- Sites: build and share websites/apps
- Downloadable Office/PDF deliverables
- Sandboxed code execution and data analysis

**Connections and voice**
- 1,400+ plugins; Gmail, Outlook, Slack, Teams, Drive, SharePoint, Salesforce, CRMs
- Voice mode with plugins (mobile/web/desktop), Voice in Work
- `@app` mentions to pull context from a connected tool

**Platform**
- Accounts, cross-device sync, share links, collaboration
- Enterprise SSO, RBAC, admin controls, ZDR
- Ads and ChatGPT Wallet

---

## 3. HeyChats capability inventory (after 1.3)

| Area | What it does |
|---|---|
| Chat | Qwen3 / Gemma 3 / Gemma 4 / Qwen 2.5; GPU with CPU fallback; stateful `.litertlm` KV cache |
| Controls | temperature, top‑K, top‑P, max tokens, context budget, system prompt, chat template |
| Agent | auto-search on live facts, up to 5 tool rounds, `SEARCH:` / `OPEN:` / `READ_PDF:`, self-review, collapsed reasoning, echo/empty retry |
| Web | 4 keyless providers in parallel, up to 99 results, relevance filter, readability extraction, 5‑min cache |
| Documents | **new:** attach PDF/Markdown/text; keyword retrieval sends only relevant excerpts |
| Memory | **new:** persistent facts (`REMEMBER:` or Settings), "About you" profile, injected into every prompt |
| Context | **new:** dropped turns are replaced with a compact extractive summary |
| Voice | **new:** speech-to-text input and read-aloud replies (system TTS, offline) |
| Vision | photo attachment for multimodal models |
| Images | SD 1.5 / DreamShaper LCM on ONNX; 256/384/512; steps, guidance, negative prompt, seed lock; gallery; save/share; XNNPACK → NNAPI → CPU |
| Chat UX | multiple chats, rename, edit, regenerate, regenerate-from, copy, share transcript, markdown, source chips, stop |
| Downloads | foreground service, notification, cancel, SHA‑256 verification, Wi‑Fi only, partial cleanup |
| Privacy | chats, images, documents and memories stay in app-private storage |

---

## 4. Gap matrix

Legend: ✅ comparable · 🟡 partial · ❌ absent · 🚫 not possible on-device

| Capability | HeyChats | ChatGPT | Status after 1.3 |
|---|---|---|---|
| Text chat | ✅ | ✅ | Model-size gap only |
| Reasoning depth | 🟡 | ✅ | Hardware-bound |
| Long context (1M) | ❌ | ✅ | 🚫 on 8 GB phones |
| Web search | 🟡 | ✅ | Works; no ranking index |
| Deep research | 🟡 | ✅ | 5 tool rounds + self-review; no editable plan |
| Page reading | ✅ | ✅ | Readability extraction |
| PDF text | ✅ | ✅ | Text-based PDFs |
| Scanned PDF OCR | ✅ | ✅ | **Added** — ML Kit Latin model, first 6 pages |
| Word/Excel/PPT | ✅ | ✅ | **Added** — text only, DOCX/PPTX/XLSX |
| Generate docs/decks/sheets | ❌ | ✅ | 🚫 no Office writer/runtime |
| Code execution / data analysis | ❌ | ✅ | 🚫 no sandbox on-device |
| Image generation | 🟡 | ✅ | Quality limited by SD 1.5 |
| Image editing / inpainting | ❌ | ✅ | **Remaining** — needs an inpainting ONNX graph |
| Image understanding | 🟡 | ✅ | Model-dependent |
| Video generation | ❌ | ✅ | 🚫 compute |
| Voice input | ✅ | ✅ | **Added** (RecognizerIntent) |
| Read aloud | ✅ | ✅ | **Added** (system TTS) |
| Live voice conversation | ❌ | ✅ | **Remaining** — needs streaming ASR + VAD |
| Memory | ✅ | ✅ | **Added** (facts + profile) |
| Custom instructions | ✅ | ✅ | System prompt + profile |
| Projects | ❌ | ✅ | **Remaining** — could map to folders |
| Attach documents | ✅ | ✅ | **Added** (PDF/Office/MD/TXT + retrieval) |
| Multi-file library | 🟡 | ✅ | Up to 5 documents per chat |
| Connectors (Gmail/Slack/Drive) | ❌ | ✅ | Requires OAuth + vendor APIs |
| Plugins / MCP | ❌ | ✅ | **Remaining** — MCP client is feasible |
| Scheduled tasks | ❌ | ✅ | **Remaining** — WorkManager |
| Agents / computer use | ❌ | ✅ | 🚫 no desktop control |
| Sites / shareable apps | ❌ | ✅ | 🚫 out of scope |
| Canvas / interactive UI | ❌ | ✅ | **Remaining** — markdown only |
| Conversation summarisation | ✅ | ✅ | **Added** (extractive) |
| Cross-device sync | ❌ | ✅ | Contradicts local-first |
| Share links / collaboration | ❌ | ✅ | Export text only |
| Enterprise SSO/RBAC | ❌ | ✅ | 🚫 out of scope |
| Open source / auditable | ✅ | ❌ | HeyChats advantage |
| Offline | ✅ | ❌ | HeyChats advantage |
| No account / key | ✅ | ❌ | HeyChats advantage |
| Zero marginal cost | ✅ | 🟡 | HeyChats advantage |

---

## 5. What shipped in 1.3

1. **Long-term memory** — `REMEMBER: …` lines and manual facts, stored in `store/memories.json`,
   injected into every system prompt, editable in Settings.
2. **"About you" profile** — a short user description prepended to every prompt.
3. **Document attachments** — PDF (text layer), Markdown and plain text; chunks scored by query
   term overlap and only the best excerpts are sent to the model.
4. **Context summarisation** — turns that no longer fit are digested into a compact summary instead
   of silently vanishing.
5. **Voice input** — the system speech recogniser fills the composer.
6. **Read aloud** — any reply can be spoken with the phone's offline TTS engine.
7. **Deeper research** — tool rounds raised from 3 to 5.
8. **Scanned-document OCR** — PDFs without a text layer are rasterised with `PdfRenderer` and read
   by ML Kit's bundled Latin recogniser (offline, first 6 pages).
9. **Office documents** — DOCX, PPTX and XLSX text is extracted from the OOXML ZIP directly, with
   no third-party parser; spreadsheet cells keep their row/column layout.

Pure-Kotlin pieces (chunking, retrieval, summarisation, memory parsing, OOXML extraction) are unit
tested.

---

## 6. What cannot be closed, and why

| Gap | Why |
|---|---|
| GPT‑6 quality / 1M context | Trillions of parameters and datacentre compute; a phone has 8–16 GB RAM |
| Connectors, plugins, Sites | Server-side OAuth apps and hosting; also breaks the no-account promise |
| Code sandbox, Office generation | Needs a JS/Python runtime and document writers; contradicts "no cloud" only partly, but is a large project |
| Video generation | Diffusion video needs tens of GB and minutes per clip |
| Computer use | Requires a desktop OS surface HeyChats does not have |

## 7. Sensible next steps

1. Local MCP client so the model can call self-hosted tools over HTTP.
2. Project folders (group chats + documents + instructions).
3. Streaming ASR for hands-free conversation.
4. Image inpainting pack for edit-style generation.
5. OCR for images attached to text-only models (the PDF path already uses the recogniser).
