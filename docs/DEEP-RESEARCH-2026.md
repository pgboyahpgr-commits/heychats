# Deep research — improving the local AI and closing the remaining feature gaps

Researched December 2026 against Google AI Edge / LiteRT-LM, ML Kit GenAI, Android
platform docs, Hugging Face model cards, and Maven publications.

Scope: how to make HeyChats' on-device AI **better (quality), faster (latency/throughput) and
cheaper (RAM/storage)**, and how to build the features that are still partial or missing.

---

## 0. Executive summary — the six moves that matter

| # | Move | Why it matters | Effort |
|---|---|---|---|
| 1 | Upgrade to LiteRT-LM **0.20.0**, enable **MTP speculative decoding**, declare the GPU native libs | Decode speed is the main UX cost; MTP is Google's recommended GPU optimisation | 1–2 d (+AGP check) |
| 2 | Switch `.litertlm` tool use to **native function calling with constrained decoding** | Removes the fragile `SEARCH:` text protocol and malformed-JSON failures | 2–3 d |
| 3 | Add a **Gemini Nano (AICore) backend** behind a capability check | On Pixel 9–11 / recent Galaxy/Xiaomi/Honor, quality jumps to a Nano-class model with **zero download**; local Gemma remains the fallback | 3–5 d |
| 4 | Replace keyword document scoring with **EmbeddingGemma 2 semantic retrieval** | Real RAG: finds the right chunk when wording differs | 2–3 d |
| 5 | Add **true 9-channel SD 1.5 inpainting** | Turns Image Studio into an editor (remove/replace objects) | 4–6 d |
| 6 | **Streaming ASR** (sherpa-onnx Zipformer or ML Kit GenAI speech) | Enables hands-free, live voice conversation | 3–4 d |

Everything below expands these, with exact APIs, dependencies and repo touchpoints.

---

## 1. Where the app stands

- Runtimes: MediaPipe `tasks-genai` 0.10.35 (`.task`) and LiteRT-LM **0.19.1** (`.litertlm`).
- Image: ONNX Runtime **1.32.0**, providers XNNPACK → **NNAPI** → CPU.
- Agent: prompt-emitted `SEARCH:` / `OPEN:` / `READ_PDF:` + `<thinking>` block.
- Retrieval: keyword scoring in `chat/Documents.kt`.
- Voice: Android `RecognizerIntent` (dictation) + system TTS.
- Missing: live voice, semantic RAG, projects, MCP, scheduling, image editing, canvas,
  connectors.

Two constraints shape every recommendation:

1. **No cloud.** AICore/Gemini Nano is on-device, so it still counts as local.
2. **8 GB phones.** Anything that adds >1 GB resident memory has to be an optional download.

---

## 2. Track A — improve the local LLM

### A1. LiteRT-LM 0.20 + MTP speculative decoding  ★ highest ROI

**What changed in 0.20.0 (23 Nov 2026):** NPU executor metadata and new NPU defaults, on top of
the 0.20 line's tool-calling and multimodal work.

**MTP (multi-token prediction / speculative decoding)** is enabled with an experimental flag
before engine creation:

```kotlin
@OptIn(ExperimentalApi::class)
ExperimentalFlags.enableSpeculativeDecoding = true

val engine = Engine(
    EngineConfig(
        modelPath = model.path,
        backend = Backend.GPU(),          // MTP is recommended on GPU backends
        cacheDir = File(context.cacheDir, "litertlm").absolutePath,
    )
)
engine.initialize()
```

Google explicitly recommends MTP for **all tasks on GPU**. Expected effect: higher decode
throughput at the same quality; Gemma 4 E2B on a Galaxy S26 Ultra is already listed at
**52 tok/s GPU decode vs 47 CPU**, with prefill **3808 vs 557 tok/s** — the GPU path is where the
win is.

**Blocker to plan for:** the repo pins 0.19.1 because 0.20.0 ships Java 25 bytecode that AGP
8.7.3's D8 cannot dex. Path:

1. Branch, bump AGP (Gradle 8.11 → matching newer Gradle), bump `litertlm-android` to `0.20.0`.
2. `./gradlew :app:assembleDebug` must dex cleanly. If D8 still rejects class-file 69, stay on
   0.19.1 and revisit when Google re-publishes; do **not** ship a half-dexed build.
3. Verify on a real phone: `ImageEngine` is unaffected; only `llm/LiteRtLmBackend.kt` changes.

**Also required for GPU (currently missing):**

```xml
<application ...>
    <uses-native-library android:name="libvndksupport.so" android:required="false" />
    <uses-native-library android:name="libOpenCL.so" android:required="false" />
</application>
```

Without these the LiteRT GPU backend cannot load its native libraries on many devices. This is
the single cheapest fix in this document and is applied in this change.

**Files:** `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`,
`llm/LiteRtLmBackend.kt` (`load()`).

---

### A2. NPU backend

LiteRT-LM supports NPU through `Backend.NPU(nativeLibraryDir = context.applicationInfo.nativeLibraryDir)`.
Vendor bundles exist for **Google Tensor, Qualcomm (QNN/AI Engine Direct), MediaTek NeuroPilot,
Intel OpenVINO**. Model files are SoC-specific (e.g. `Gemma3-1B-IT_q4_ekv1280_sm8750.litertlm`).

Design: extend the existing provider chain to `NPU → GPU → CPU`, only when the installed model's
file name or metadata matches the device SoC. NPU gives the biggest prefill win and lower power,
but a wrong bundle fails to load, so it must stay a *try-then-fall-back* path, like the image
engine.

**Files:** `llm/LiteRtLmBackend.kt` (`load`), `data/ChatModels.kt` (add NPU variants with SoC in
the badge), `ModelsScreen` filtering.

---

### A3. Native tool calling with constrained decoding  ★ quality

LiteRT-LM 0.20 supports `ToolSet` + `@Tool` / `@ToolParam` (schema generated automatically) or
`OpenApiTool`, and the runtime constrains decoding so the model emits valid tool JSON:

```kotlin
class ChatTools : ToolSet {
    @Tool(description = "Search the web for current facts")
    fun webSearch(
        @ToolParam(description = "Search query") query: String,
        @ToolParam(description = "Number of results, 1-20") count: Int = 10,
    ): Map<String, Any> = Tools.searchForModel(query, count)

    @Tool(description = "Read a URL from the search results")
    fun readPage(@ToolParam(description = "Exact https URL") url: String): Map<String, Any> = ...

    @Tool(description = "Extract text from a PDF URL")
    fun readPdf(@ToolParam(description = "Exact https URL") url: String): Map<String, Any> = ...
}

val conversation = engine.createConversation(
    ConversationConfig(
        tools = listOf(tool(ChatTools())),
        automaticToolCalling = false,   // we want our own UI steps and source list
        ...
    )
)
```

With `automaticToolCalling = false`, `sendMessage()` returns `Message.toolCalls`; execute them,
send back `Message.tool(Contents.of(Content.ToolResponse(...)))`, and keep the existing step/source
UI. Tool support is model-dependent (e.g. **FunctionGemma 270M**), so keep the current text
protocol as the fallback for models without tool metadata.

Why this beats the current approach: no regex parsing, no invented URLs, no "SEARCH:" leaking into
answers, and multiple tool calls per turn.

**Files:** new `chat/LiteRtTools.kt`, `llm/LiteRtLmBackend.kt`, `chat/ChatAgent.kt`
(branch on `backend.nativeTools`).

---

### A4. Reasoning that is actually on

`LiteRtLmBackend.beginTurn()` currently hard-codes `ThinkingConfig(enableThinking = false)` even
though the UI exposes a "Reasoning" toggle. LiteRT-LM delivers thoughts on a separate `thought`
channel and supports a token budget:

```kotlin
ThinkingConfig(enableThinking = settings.deepThink, thinkingTokenBudget = 512)
```

Then read `message.channels["thought"]` and feed it into the existing collapsed
`ReasoningBlock`. This makes "Reasoning" real for `.litertlm` models instead of relying only on a
`<thinking>` prompt.

**Files:** `LiteRtLmBackend.kt`, `ChatAgent.kt` (Outcome.thinking), `ChatScreen` (already renders).

---

### A5. Hybrid Gemini Nano backend (AICore)  ★ biggest quality jump on flagships

As of late 2026 ML Kit ships **direct model access to Gemini Nano**:

| API | Artifact | Status |
|---|---|---|
| Prompt / direct model access | `com.google.mlkit:genai-prompt:1.0.0-beta5` | beta |
| Agentic workflows (`AgentRunner`) | same artifact | beta |
| Summarization | `com.google.mlkit:genai-summarization:1.0.0-beta1` | beta |
| Embeddings (EmbeddingGemma 2) | `com.google.mlkit:genai-embedding:1.0.0-alpha1` | preview |
| Speech recognition | `com.google.mlkit:genai-speech-recognition:1.0.0-alpha2` | alpha |
| TTS / translation | `genai-text-to-speech`, `genai-speech-translation` | alpha |

`GenerativeModel` supports custom prompts, client-managed multi-turn history, multimodal input
(image + text), **typed structured output**, and streaming. `AgentRunner` adds session management
and multi-step tool loops.

**Device coverage is the catch:** Pixel 9/10/11, recent Galaxy S/Z, Honor Magic, Xiaomi 15/17,
vivo, OPPO, iQOO flagships. Mid-range and older phones get nothing.

Recommended architecture:

```
ChatBackend
├── NanoBackend      (if AICore feature AVAILABLE/DOWNLOADABLE)
├── LiteRtLmBackend  (.litertlm)
└── MediaPipeBackend (.task)
```

Rules:
- Probe availability at model-selection time; show "Gemini Nano · built into this phone" as a
  zero-download option.
- If Nano is `DOWNLOADABLE`, offer a one-tap Wi-Fi download (system-managed, not our 2 GB flow).
- Never mix: one turn runs entirely on Nano, so tool/steps code must go through the same
  `ChatBackend` interface.
- Privacy copy stays true: Nano runs on-device, but it is a **system service**, so update the
  Settings "100% on device" wording to distinguish app-managed weights from AICore.

**Files:** new `llm/NanoBackend.kt`, `ChatBackend.forModel`, `ModelsScreen` (device row),
`SettingsScreen` (privacy copy).

---

### A6. Better model choices and packaging

- **Gemma 4 E2B** (2.6 GB, `.litertlm`) is the current quality leader that still fits 8 GB; its
  GPU prefill is ~7× CPU. Keep it the "best quality" default.
- **Gemma 3n E2B** (3.7 GB, gated) for audio/video-capable multimodal.
- **FunctionGemma 270M**: tiny, tool-tuned model — ideal as a *router* that decides whether to
  search/read or answer, then hands off to the big model (two-stage agent). ~270 MB.
- **NPU bundles** per SoC for the models above (A2).
- Keep Qwen3 0.6B as the low-RAM fallback.

Add `minRamGb` gating on install (already modelled in `ChatModelSpec` but not enforced) and a
warning when free RAM < model size × 1.2.

---

### A7. Agent quality (no new dependency)

Cheap prompt/loop upgrades that measurably help small models:

1. **Plan-then-act**: one extra line in the system prompt asking for a 1-line plan before tools.
2. **Query rewriting**: before searching, ask the model for 2–3 keyword queries (cheap, 60 tokens)
   and search the best one; today the raw user sentence is used.
3. **Evidence-first answers**: require the model to cite `[n]` against the numbered results we
   already send, then map to source chips.
4. **Context compaction**: current summary is extractive; replace with a model-generated 120-word
   summary when dropped history exceeds ~30% of the budget (runs once, not per turn).
5. **Stop sequences / repetition penalty**: `SamplerConfig` currently sets only topK/topP/temp;
   expose `repetitionPenalty` if the runtime supports it, to curb small-model loops.

**Files:** `chat/ChatAgent.kt`, `llm/Prompt.kt`, `llm/LiteRtLmBackend.kt`.

---

## 3. Track B — features that are partial or missing

### B1. Semantic RAG with EmbeddingGemma 2  ★

Current retrieval is keyword overlap (`Documents.retrieve`). It fails when the question says
"refund policy" and the document says "money-back guarantee".

Options:

| Option | Model | Storage | Notes |
|---|---|---|---|
| **MediaPipe Semantic Retriever** | EmbeddingGemma V2 (270M text / 440M +vision / 740M omni) | built-in vector store | Handles embed + index + query in one task; 768-dim |
| ML Kit GenAI Embeddings | EmbeddingGemma 2 via AICore | we store vectors | Only on AICore devices; no extra download |
| Own index | embedder + cosine in Kotlin | JSON/SQLite | Full control, no extra SDK |

Recommendation: **MediaPipe Semantic Retriever** for universality, with keyword scoring kept as a
fallback when the model is not downloaded. Chunk with the existing `Documents.chunk()`; store
vectors alongside `ChatDocument`; retrieve top-5 by cosine, then MMR to avoid near-duplicates.

Expected: far better answers over long PDFs and a foundation for cross-chat "library" search (B8).

**Files:** `chat/Documents.kt`, `data/Models.kt` (`ChatDocument.embeddings`), `AppViewModel`
(download and lifecycle of the embedding model), `ModelsScreen`.

---

### B2. Live voice conversation

Two viable paths:

| Path | Pros | Cons |
|---|---|---|
| **sherpa-onnx** streaming Zipformer int8 (~68 MB, Apache-2.0, Kotlin AAR) + Silero VAD | Works on every device, native streaming, barge-in possible | Extra native libs (~15 MB/ABI), model download, no punctuation unless added |
| **ML Kit GenAI speech recognition** (`1.0.0-alpha2`) | No extra download, high quality, word timings | AICore devices only, alpha API |
| Android `SpeechRecognizer` (current) | Zero deps | Short sessions, no partials guarantee, needs a recogniser app |

Architecture: VAD detects speech → streaming ASR emits partials → on endpoint, send to the model
→ stream the answer into TTS → user speech interrupts (pause TTS, cancel generation). Reuse
`Speech` for playback now; optionally move to `genai-text-to-speech` for better voices later.

**Files:** new `voice/VoiceSession.kt`, `ChatScreen` (hands-free mode), `build.gradle.kts`.

---

### B3. MCP client (tools from the user's own servers)

`io.modelcontextprotocol:kotlin-sdk:0.16.0` is on Maven Central. An MCP client lets the model call
tools the user runs locally/LAN (files, Home Assistant, databases).

Design constraints:
- **Opt-in**, server list in Settings with URL + optional bearer token.
- Only `http(s)` and **never** private/loopback ranges unless the user explicitly enables
  "allow LAN" (reuse `WebSearch.isSafeUrl` logic, inverted).
- Tool list is fetched at connect time and surfaced in the tool menu; each call shows a step.
- Map MCP tools into the same `Tools`/`ToolOutcome` shape; for LiteRT, expose them through
  `OpenApiTool` so constrained decoding applies.
- Timeouts + output caps (MCP servers can return megabytes).

Effort: 3–5 days including a permission/consent screen.

---

### B4. Projects / folders

ChatGPT "Projects" = grouped chats + files + instructions. Minimal local version:

- `Conversation.folderId: Long?`, `Folder(id, name, instructions, createdAt)`.
- Chats screen: folder chips + "Move to folder".
- Folder instructions prepended to the system prompt (same path as `userProfile`).
- Folder-level document library (share documents across its chats).

This also gives the multi-file library (B7) a natural home.

**Files:** `data/Models.kt`, `AppStore`, `ChatsScreen`, `ChatAgent`, `AppViewModel`.

---

### B5. Scheduled / proactive tasks

`WorkManager` (Android's recommended persistent scheduler) can run a periodic worker with
`setForeground()` for long work. Practical design:

- A "task" = chat id + prompt + schedule (daily/weekly/charging-only/Wi-Fi-only).
- Worker loads the model, runs one agent turn, stores the reply as a new message, posts a
  notification.
- Constraints: `requiresCharging` + `requiresDeviceIdle` by default; refuse >1 concurrent task;
  hard cap runtime (~10 min) and model size (≤2 GB) to avoid battery/RAM abuse.

This is the mobile equivalent of ChatGPT scheduled tasks without a server.

---

### B6. Image editing — true inpainting  ★

The current engine is 4-channel txt2img. Real inpainting needs a **9-channel UNet**
(`latent 4 | mask 1 | masked-image latent 4`) plus a **VAE encoder**.

Concrete, phone-sized pack (verified on HF): `Lusqueta/openvitro-sd15-inpaint-int8` —
text_encoder 238 MB, vae_encoder 137 MB, vae_decoder 198 MB, unet 863 MB (~1.4 GB total, int8).
A QNN/NPU variant (`AbrahamPJ/dreamshaper-8-inpainting-qnn`) runs 512×512/20 steps in ~3.9 s on a
Galaxy S25 Ultra.

Implementation steps:
1. Add `vae_encoder` to the pack layout and `ImageEngine.load`.
2. New sampler path: encode init image → build 9-channel UNet input (`mask`, `masked_latents`).
3. UI: draw-mask canvas over the last generated/attached image + strength slider.
4. Optional: brush size, "erase" mode (prompt = ""), before/after compare.
5. Keep txt2img untouched; inpaint is a separate `ImageJob` mode.

**Files:** `img/ImageEngine.kt`, `data/ImageModels.kt`, `ImagesScreen`, `ImageViewer`.

---

### B7. Multi-file library

Global document store (not per-chat), with folder/project links:

- `Document(id, name, text, size, addedAt)` + chunk rows.
- Deduplicate by SHA-256 of the bytes.
- Chat attaches document IDs, not copies.
- Search across the library uses the semantic index from B1.
- Export/delete per document; show storage used.

---

### B8. Canvas / interactive answers

Today: markdown only. A pragmatic "canvas-lite":

- Ask the model for a JSON block with `{type: "table"|"chart"|"checklist"|"code", ...}`.
- Render natively in Compose (table, simple bar/line chart, checkboxes, code block with copy).
- Persist the block with the message; add "Open in canvas" for full-screen editing of text blocks.
- Optional: export table → CSV, code → file.

This closes most of the perceived gap without an HTML/JS runtime.

---

### B9. Connectors (Gmail/Calendar/Drive/Slack)

High value, high cost: OAuth client IDs, restricted-scope verification (Google), token storage,
per-provider APIs, and a server component for refresh tokens if you want reliability.
On-device-only OAuth is possible (PKCE, tokens in EncryptedSharedPreferences) but each provider
needs its own consent screen. Recommend deferring until the local tool loop (B3/MCP) exists, then
ship **MCP servers** for the common apps instead of native SDKs.

---

### B10. Small closers

- **OCR for images**: `Ocr.imageToText` was removed during the audit; re-add it and, for
  text-only models, append the recognised text to the prompt when a photo is attached.
- **Better TTS**: `genai-text-to-speech` (alpha) on AICore devices vs system TTS.
- **Summarise chat**: task API `genai-summarization` for a 1–3 bullet chat summary (beta).
- **Image batch/seed sweeps**: 4 variations per tap with locked seed, grid in the gallery.

---

## 4. Recommended roadmap

### P0 — 1–2 weeks, highest impact, low risk

| Item | Why | Effort | Success check |
|---|---|---|---|
| GPU native-library manifest fix | LiteRT GPU may not load at all | 5 min | GPU note disappears; `Log.i` shows GPU |
| LiteRT 0.20 + MTP | 1.2–2× decode | 1–2 d | tok/s before/after on same prompt |
| Native tool calling (0.20) | Removes malformed tool JSON | 2–3 d | 20 tool prompts, 0 leaks |
| Reasoning budget on `.litertlm` | "Reasoning" toggle currently lies | 0.5 d | thoughts render collapsed |
| Gemini Nano backend | Huge quality jump on flagships | 3–5 d | Pixel/Samsung run without download |

### P1 — 2–4 weeks

Semantic RAG (EmbeddingGemma 2) · streaming ASR · inpainting pack · MCP client · projects/folders.

### P2 — later

Scheduled tasks · canvas-lite · multi-file library · connectors via MCP · chat summarisation.

---

## 5. Risks and licensing

- **ML Kit GenAI terms**: GenAI APIs have their own terms and are beta/alpha — no SLA, possible
  breaking changes. Gate them behind runtime availability and keep the LiteRT path.
- **Device fragmentation**: Nano coverage is flagships only; never make it the only backend.
- **NPU bundles**: SoC-specific, large, and vendor-licensed. Keep them optional downloads and
  fall back cleanly.
- **NNAPI**: deprecated in Android 15 and **scheduled for removal in 2027**. The image engine's
  NNAPI provider must be replaced (QNN EP for Snapdragon, or drop to XNNPACK/CPU) before then.
- **Model licences**: Gemma terms for Gemma derivatives; EmbeddingGemma 2 is Apache-2.0;
  SD 1.5 inpainting packs are CreativeML OpenRAIL-M (commercial use with restrictions).
- **Battery/thermals**: MTP + GPU + NPU raise power draw; expose a "battery saver" that forces CPU
  and fewer threads.

---

## 6. Sources

- LiteRT-LM Android guide (tools, MTP, NPU, thinking): https://developers.google.com/edge/litert-lm/android
- LiteRT-LM overview and model benchmarks: https://developers.google.com/edge/litert-lm/overview
- LiteRT-LM v0.20.0 release: https://github.com/google-ai-edge/LiteRT-LM/releases/tag/v0.20.0
- LiteRT NPU guide: https://developers.google.com/edge/litert/next/litert_lm_npu
- LiteRT 2.4.0 / CompiledModel: https://developers.google.com/edge/litert/android
- ML Kit GenAI overview: https://developers.google.com/ml-kit/genai
- ML Kit Prompt API (Gemini Nano): https://developers.google.com/ml-kit/genai/prompt/android
- ML Kit GenAI speech recognition: https://developers.google.com/ml-kit/genai/speech-recognition/android
- ML Kit embeddings / EmbeddingGemma 2: https://developers.google.com/ml-kit/genai/embedding/android
- EmbeddingGemma 2 announcement: https://blog.google/innovation-and-ai/technology/developers-tools/embeddinggemma-2
- MediaPipe Semantic Retriever: https://developers.google.com/edge/mediapipe/solutions/retrieval/semantic_retriever/android
- NNAPI deprecation / removal: https://developer.android.com/ndk/guides/neuralnetworks
- ONNX Runtime NNAPI EP: https://onnxruntime.ai/docs/execution-providers/NNAPI-ExecutionProvider
- SD 1.5 inpaint ONNX int8 pack: https://huggingface.co/Lusqueta/openvitro-sd15-inpaint-int8
- SD1.5 9-channel inpaint on Snapdragon NPU: https://huggingface.co/AbrahamPJ/dreamshaper-8-inpainting-qnn
- sherpa-onnx: https://github.com/k2-fsa/sherpa-onnx
- MCP Kotlin SDK: https://central.sonatype.com/artifact/io.modelcontextprotocol/kotlin-sdk
- WorkManager scheduling: https://developer.android.com/develop/background-work/background-tasks/persistent
