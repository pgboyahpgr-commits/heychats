# What's left — current analysis

Audited 3 December 2026 against `master` (`e15e729`). Sources: full read of the UI layer,
`ChatAgent`, `Documents`, `Tools`, both LLM backends, `ImageEngine`, `Ocr`, the manifest,
Gradle config, tests and the three existing docs. UI states were also checked on the emulator
(home, drawer, chat, Images, Models, Settings hub and General, light and dark).

This is a working list, not a promise. Each item says where it lives and what "done" means.

---

## 1. Status at a glance

| Area | State | Notes |
|---|---|---|
| Chat (local, offline) | ✅ | `.litertlm` stateful + `.task`; GPU→CPU fallback |
| Chat UI | ✅ | Drawer, model picker, streaming, reasoning, sources, edit/regenerate |
| Web search + page reading + PDF | ✅ | 4 keyless providers, 99 results, readability |
| Documents (PDF/Office/OCR) | 🟡 | 5 per chat, keyword retrieval, PDF-only OCR |
| Memory + profile | 🟡 | Manual + `REMEMBER:`; not editable, no auto-extraction |
| Context handling | 🟡 | Extractive summary, no model-written summary |
| Voice | 🟡 | Dictation + read-aloud; no live conversation |
| Image generation | 🟡 | SD 1.5 txt2img only; no edit/inpaint/img2img |
| Navigation / settings | ✅ | Drawer + dedicated Settings pages |
| Agent tooling | 🟡 | Prompt-emitted tools, 5 rounds; no native/MCP tools |
| Projects / library | ❌ | No folders, no shared document store |
| Scheduling / automation | ❌ | No WorkManager tasks |
| Backup / portability | ❌ | No export/import; `allowBackup=false` |
| Accessibility / i18n | ❌ | Hardcoded strings, 28 dp targets, no adaptive icon |
| Release hygiene | ❌ | README points at 1.2, no `v1.3` tag |

Legend: ✅ done · 🟡 partial · ❌ missing.

---

## 2. P0 — correctness and consistency (fix before the next release)

These are places where the app promises something the code does not do, or where the next
Android release breaks it.

### 2.1 "Reasoning" is a no-op on `.litertlm` models
`llm/LiteRtLmBackend.kt` builds every conversation with `ThinkingConfig(enableThinking = false)`,
while the UI exposes a Reasoning toggle and shows a "Reasoning" chip. For MediaPipe the
`<thinking>` prompt works; for LiteRT it never runs. Either honour the setting
(`enableThinking = settings.deepThink`, `thinkingTokenBudget = 512`) and render
`message.channels["thought"]`, or disable/annotate the toggle for that backend.

**Done when:** toggling Reasoning on a Gemma `.litertlm` model produces a collapsed thoughts block,
and the setting is not silently ignored.

### 2.2 Release metadata and docs have drifted
- `app/build.gradle.kts`: `versionCode 4`, `versionName "1.3"`.
- Git tags: `v1.2` is the latest; there is no `v1.3`.
- `README.md` still links `HeyChats-1.2-*.apk` and says "Install the latest build".
- `docs/CHATGPT-COMPARISON.md` says "What shipped in 1.3" but also lists next steps that overlap
  `DEEP-RESEARCH-2026.md`.

**Done when:** README links the current APKs, a `v1.3` tag exists, and one document owns the
roadmap (this one), with the other two pointing to it.

### 2.3 NNAPI disappears in 2027
`img/ImageEngine.kt` still lists NNAPI as the second provider. Google deprecated NNAPI in Android 15
and schedules removal in 2027. The practical replacement is XNNPACK/CPU plus an optional QNN
execution provider for Snapdragon.

**Done when:** the NNAPI attempt is either replaced by QNN or removed with a logged reason, before
the 2027 platform drop.

### 2.4 Notification permission is requested at launch
`MainActivity` asks for `POST_NOTIFICATIONS` immediately on first run, before the user starts a
download. This is the classic permission-antipattern: ask when the first download begins, with a
one-line explanation, and keep the app working if refused.

### 2.5 Touch targets and contrast
`MiniAction` and several icon buttons are 26–30 dp (`ChatScreen.kt`), below the 48 dp Android
guideline. Muted text is mostly fine on the new palette, but the 15 dp icons in action rows are
hard to hit.

**Done when:** interactive icons are ≥ 48 dp touch bounds (visual size can stay small via padding),
verified with the accessibility scanner.

### 2.6 Hardcoded UI strings, one string resource
`app/src/main/res/values/strings.xml` contains only `app_name`; every screen writes English
literals inline. This blocks translation and makes copy changes a code change.

**Done when:** user-facing strings move to `strings.xml` (at least the main screens), with the
existing English as the default.

### 2.7 Launcher icon and splash
`android:icon="@drawable/ic_launcher_fg"` is a plain vector — no adaptive icon (`mipmap-anydpi-v26`),
no monochrome layer, no themed splash. On modern launchers it looks like a legacy app.

### 2.8 No backup, export or import
`allowBackup="false"` is defensible for privacy, but there is no manual path either: re-installing
loses chats, memories and settings. A local JSON/ZIP export (chats, memories, profile, settings —
never model files) plus an import screen closes this without touching the cloud.

---

## 3. P1 — the features users will notice next

### 3.1 Semantic document retrieval (EmbeddingGemma 2)
Today `chat/Documents.kt` is BM25-ish term overlap, capped at 3 chunks / 2,000 chars. It misses
paraphrases ("refund policy" vs "money-back guarantee") and cannot search across chats.
EmbeddingGemma 2 (270 M, 768-dim, Apache-2.0) or MediaPipe Semantic Retriever would replace the
scoring step; keep keywords as the no-model fallback.

**Files:** `chat/Documents.kt`, `data/Models.kt` (`ChatDocument`), `AppViewModel`, Models page.

### 3.2 Live voice conversation
Dictation is one-shot. Streaming ASR + VAD (sherpa-onnx Zipformer ~68 MB int8, or ML Kit GenAI
speech on AICore devices) plus barge-in would give hands-free chat and read-aloud replies.

### 3.3 Image editing / inpainting
`ImageEngine` loads exactly `text_encoder`, `unet`, `vae_decoder` and only runs txt2img. A 9-channel
SD 1.5 inpaint pack (needs `vae_encoder` + mask + masked-image latents) turns Image Studio into an
editor. This is the single most visible image gap.

### 3.4 MCP client
`io.modelcontextprotocol:kotlin-sdk:0.16.0` would let the model call user-run tools (files, Home
Assistant, local DBs). It needs a server list, consent per tool, private-range blocking, timeouts
and output caps before it is safe to ship.

### 3.5 Projects / folders
`Conversation` has no `folderId`. A folder = name + instructions + shared files; chats can move
between folders. This is also the natural home for the shared document library (3.6).

### 3.6 Multi-file library
Current model: up to 5 documents **per chat**, 60 k chars each, deleted with the chat. A global
library with dedupe (SHA-256), search, storage usage and per-chat linking is the next step.

### 3.7 Download manager page
Progress exists only inside the Models/Images cards. There is no single place to see queued,
active and failed downloads, pause/resume or cancel all. The downloader already supports HTTP
range resume, so this is mostly UI.

### 3.8 Per-chat model and temporary chats
Switching the model changes the global default for every chat (`selectChatModel` writes settings),
and every chat is saved. ChatGPT-style per-chat override + an incognito chat (not persisted, not
memorised) are small data-model changes with high perceived value.

### 3.9 Chat polish that still reads as "basic"
- Composer keyboard has no **Send** IME action; you must tap the button.
- Code blocks have no copy button (ChatGPT's most-used detail).
- No message timestamps, no "copy link" on sources, no long-press menu.
- Drawer "Search chats" only navigates home; it does not focus the search field.
- Chat search matches titles and message text, not attached document text.
- No pin/archive/favourite chats; drawer caps recent at 25 with no "See all".
- Deleting a model deletes its files with no confirmation.

---

## 4. P2 — bigger bets and parity projects

| Item | What it needs | Effort | Notes |
|---|---|---|---|
| Scheduled tasks | WorkManager + notification + model load on a schedule | 4–6 d | charging/Wi-Fi constraints, hard runtime cap |
| Canvas / interactive answers | Structured-output JSON + native Compose renderers | 1–2 w | tables, charts, checklists, editable text |
| Gemini Nano backend | `com.google.mlkit:genai-prompt:1.0.0-beta5`, capability gate | 3–5 d | flagship-only; zero download |
| Native tool calling | LiteRT-LM 0.20 `ToolSet` + constrained decoding | 2–3 d | blocked by AGP/Java 25 dex issue |
| MTP / NPU | `ExperimentalFlags.enableSpeculativeDecoding`, `Backend.NPU` | 2–4 d | needs 0.20 + SoC-specific bundles |
| Image OCR for attachments | Re-add `Ocr.imageToText`, feed text-only models | 1 d | recogniser already bundled |
| Better TTS | `genai-text-to-speech` alpha on AICore | 2 d | system TTS stays fallback |
| Chat summarisation | `genai-summarization` beta or model-written summary | 1–2 d | replaces extractive `summaryOf` |
| Batch image variations | 4 images per tap, locked seed, grid | 1–2 d | scheduler already supports seeds |
| Legacy Office | `.doc/.ppt/.xls` parsers | 3–5 d | OOXML only today |
| Connectors (Gmail/Drive/Slack) | OAuth + per-vendor APIs or MCP servers | 2–4 w | highest cost, verification burden |

---

## 5. Engineering quality backlog

1. **Tests are thin where it hurts.** 33 unit tests cover tokenisation, scheduling, PDF/Office,
   retrieval, readability and URL safety. There are **no tests for** `ChatAgent` tool parsing,
   memory directive edge cases beyond regex, settings JSON round-trips, `AppStore` persistence, or
   `Downloader` resume/checksum. No UI or instrumentation tests at all.
2. **No migration story for the JSON store.** `AppStore` writes atomically (`.tmp` + rename), which
   is good, but there is no schema version and no migration hook. Adding a field is fine; renaming
   one will silently drop data.
3. **No performance harness.** Tokens/s is shown per message, but there is no repeatable benchmark
   (fixed prompt, cold/warm load, prefill vs decode) to prove MTP or NPU improvements.
4. **No crash diagnostics.** Deliberate for privacy, but a local, opt-in "last crash" log would make
   device reports actionable without a network.
5. **No adaptive layout.** Phones only: the drawer is modal, the gallery is a fixed 2-column grid,
   chat is single-pane. Tablets/foldables get a stretched phone UI.
6. **Font scaling.** Fixed heights (150 dp gallery tiles, 44–52 dp composer, 56 dp thumbnails) will
   clip at 200% font scale. Needs a pass with large fonts enabled.
7. **RTL.** `supportsRtl="true"` but several arrows and paddings are hardcoded left/right; audit with
   an RTL locale.
8. **Model memory accounting.** `minRamGb` is displayed but never enforced; installing a 2.3 GB
   Gemma 4 on a 4 GB phone succeeds and then fails at load.

---

## 6. Suggested order

### Next 5 commits (small, safe, high value)
1. Honour `ThinkingConfig` for `.litertlm` + tests for the toggle.
2. Fix README/version drift and tag `v1.3`.
3. Composer IME Send + code-block copy + 48 dp touch targets.
4. Adaptive launcher icon + move the notification permission to first download.
5. Export/import of chats, memories and settings (no models).

### Then (one milestone each)
6. Semantic retrieval with EmbeddingGemma 2, keyword fallback.
7. Inpainting pack + mask editor.
8. Live voice (sherpa-onnx) with barge-in.
9. MCP client with consent UI.
10. Projects + shared document library.

### Deliberately last
Scheduled tasks, canvas, connectors, Nano/NPU/MTP (all blocked on either a large dependency or
device-specific testing).

---

## 7. Not worth attempting on-device

| Gap | Why |
|---|---|
| 1M-token context / GPT‑6 quality | RAM and compute; no phone-class substitute |
| Video generation | Tens of GB and minutes per clip |
| Computer use / desktop control | No desktop surface to control |
| Cross-device sync | Contradicts the local-first promise |
| Enterprise SSO / RBAC | No accounts, no server |

These are product boundaries, not bugs; keep them documented so the gap list stops being read as a
to-do list.
