# Codebase audit — December 2026

A full read-through of `app/src/main/java` (plus manifest, Gradle, resources) checking two things:
that every feature the README/docs claim actually exists in code, and that the code is correct.

## Feature verification

| Claim | Where | Status |
|---|---|---|
| Local chat on `.litertlm` (stateful KV) and `.task` | `llm/LiteRtLmBackend.kt`, `llm/LlmEngine.kt` | ✅ |
| GPU → CPU automatic fallback | both backends | ✅ |
| Reasoning block, tool loop, self-review | `chat/ChatAgent.kt` | ✅ |
| Keyless search, 4 providers in parallel | `web/WebSearch.kt` | ✅ |
| Up to 99 results, trimmed observation | `web/WebSearch.kt`, `chat/Tools.kt` | ✅ |
| Readability page extraction | `web/Readability.kt` | ✅ |
| `read_pdf` | `pdf/PdfTextExtractor.kt`, `chat/Tools.kt` | ✅ |
| Scanned PDF OCR | `ocr/Ocr.kt` + `AppViewModel.importDocument` | ✅ |
| DOCX / PPTX / XLSX text | `office/OfficeTextExtractor.kt` | ✅ |
| Document retrieval | `chat/Documents.kt`, `ChatAgent` | ✅ |
| Long-term memory + profile | `data/Memory.kt`, `AppStore`, `ChatAgent` | ✅ |
| Context summarisation | `llm/Prompt.kt` (MediaPipe **and** LiteRT after this audit) | ✅ |
| Voice input + read-aloud | `ChatScreen`, `ui/Speech.kt`, manifest `<queries>` | ✅ |
| Vision image prompts | `MediaPipeBackend`, `LiteRtLmBackend` | ✅ |
| XNNPACK → NNAPI → CPU image sessions | `img/ImageEngine.kt` | ✅ |
| LCM vs DDIM sampling | `ImageEngine` | ✅ |
| SHA-256 verification | `Downloader`, `AppViewModel` (curated path fixed here) | ✅ |
| Debug PNG to external dir + MediaStore | `AppViewModel.saveGenerated` | ✅ |
| Foreground download service + cancel | `service/DownloadService.kt` | ✅ (fixed) |
| 5 documents per chat, 60k chars | `AppViewModel` | ✅ |

## Bugs found and fixed

1. **File-descriptor leak in downloads** — `RandomAccessFile` was closed only on the success
   path; every failed/cancelled attempt leaked a handle. Now closed with `use {}`.
2. **Descriptor leak in OCR** — `ParcelFileDescriptor` handed to `PdfRenderer` was never closed.
   Now closed in `finally`.
3. **Double session memory in MediaPipe** — a new session was created before the previous one was
   closed, briefly doubling KV-cache memory on 6–8 GB phones. Old session now closes first.
4. **LiteRT ignored the context budget** — it hard-coded `takeLast(10)` and dropped older turns
   with no summary. It now uses `Prompt.fitDetailed` + `summaryOf`, same as MediaPipe.
5. **Document retrieval ran on the main thread** — up to 300k characters scored during a chat turn
   could jank the UI. Moved to `Dispatchers.Default`.
6. **SSRF guard gaps** — shorthand IPv4 (`127.1`, `2130706433`), IPv6 literals and single-label
   hostnames were accepted. All rejected, and the function is now JVM-tested.
7. **Image repos installed as chat models** — the Hugging Face search tab offered per-file downloads
   for ONNX repos and routed them through `downloadChatModel`. Image files are now read-only there,
   with a pointer to Curated, and `downloadChatModel` rejects non-`.task`/`.litertlm` files.
8. **Curated downloads skipped checksum verification** — curated specs carry only a size, so the
   SHA-256 lookup added in 1.2 never ran on the main install path. The hash is now fetched from the
   Hub before downloading.
9. **Failed download kept the foreground service alive forever** — and, worse, blocked the service
   from starting on the next download. The notification now only tracks active transfers, and the
   service restarts based on active (not total) entries.
10. **30 fps animated scrolling** — the chat list ran `animateScrollToItem` on every streamed token.
    It now animates only when the message count changes and otherwise jumps only if not at the top.
11. **Installed-state mismatch** — curated cards compared `fileName` with the bare file name while
    the store uses `path.replace('/', '_')`, so nested files always looked uninstalled. Fixed.
12. **Unbounded response reads** — search pages and PDFs were read into memory without a cap. Reads
    are now bounded (2 MB pages, existing 8 MB PDF limit).
13. **Sharing huge transcripts could crash** — `EXTRA_TEXT` above the Binder limit throws. Shared
    text is capped at 300k characters with a truncation note.
14. **TTS/recogniser discovery on Android 11+** — missing `<queries>` entries for `TTS_SERVICE` and
    `RecognitionService`. Added.
15. **Documents-only chats disappeared on restart** — the loader required at least one message.
    It now keeps chats that have documents.
16. **"About you" profile ignored when memory was off** — the profile is static context; it is now
    always injected while remembered facts stay gated.
17. **UNet output validation** — a short tensor was returned as-is and crashed later with an opaque
    index error; it now fails with a clear message, and the VAE output is length-checked.
18. **CLIP text encoder inputs** — only the first input was fed; exports that also declare
    `attention_mask` failed with "Missing Input". Every integer input is now supplied (mask = ones).
19. **ONNX `SessionOptions` leak** — options were left to the GC on every provider retry. Closed
    after the sessions are built.
20. **Office/zip entry cap** — oversized entries are skipped instead of partially parsed.

## Remaining known limitations

- ONNX/`ImageEngine` and the LLM runtimes still need a physical 8 GB phone for real quality and
  speed verification; the emulator OOMs while loading the diffusion pack.
- `PassThrough`-style importer for legacy `.doc/.ppt/.xls` is not implemented (modern OOXML only).
- Curated model hashes are fetched with one extra metadata request per install.

## Checks

`./gradlew :app:testDebugUnitTest :app:assembleRelease` — see the commit message for the result.
