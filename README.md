# HeyChats

A local-first ChatGPT-style Android app. Chat, web access and image generation all run **on the
phone** — no account, no API key, no server.

## Downloads

Install the latest build from [Releases](https://github.com/pgboyahpgr-commits/heychats/releases/latest):

| APK | Size | Install it on |
| --- | --- | --- |
| [`HeyChats-1.2-arm64-v8a.apk`](https://github.com/pgboyahpgr-commits/heychats/releases/latest/download/HeyChats-1.2-arm64-v8a.apk) | 94 MB | **Any modern phone** — pick this one |
| [`HeyChats-1.2-armeabi-v7a.apk`](https://github.com/pgboyahpgr-commits/heychats/releases/latest/download/HeyChats-1.2-armeabi-v7a.apk) | 52 MB | Older 32-bit phones |
| [`HeyChats-1.2-x86_64.apk`](https://github.com/pgboyahpgr-commits/heychats/releases/latest/download/HeyChats-1.2-x86_64.apk) | 112 MB | Android emulators |

Open the APK on the phone and allow "install unknown apps" when prompted. The app needs Android 8.0
(API 26) or newer. No model is bundled: after installing, open **Models** and download one (Qwen3 0.6B
tiny is 340 MB), then **Images** for a diffusion pack.

## What it does

- **On-device chat** with Qwen3 / Gemma 3 / Gemma 4 / Qwen 2.5 in `.litertlm` and `.task` formats.
  `.litertlm` models run on the stateful LiteRT-LM runtime (KV cache kept between turns);
  `.task` models run on MediaPipe LLM Inference.
- **Free web search** with no key: DuckDuckGo Lite → Google basic HTML → Bing RSS → Wikipedia,
  with a relevance filter so a tiny model does not answer from unrelated headlines. The providers
  run in parallel, and `read_page` keeps only the article body (dropping menus, banners and
  footers) before handing text to the model.
- **Self-reprompting agent**: the model writes a `<thinking>` block, may emit `SEARCH:` / `OPEN:`
  tool calls, sees the real results in an `<observation>` block, then rewrites and self-reviews.
- **Image generation** offline with ONNX Runtime (Stable Diffusion 1.5 / DreamShaper LCM, fp32 or
  fp16 graphs). Sessions use the XNNPACK accelerator when available, then NNAPI, and fall back to
  CPU — the whole pack loads on one provider so a run never mixes accelerated and CPU nodes.
  DDIM checkpoints use the deterministic DDIM update; LCM checkpoints use the consistency-model
  boundary conditions and renoising, which is what they are distilled for.
- **Long-term memory**: the model can save facts with `REMEMBER: …`, and you can add or edit
them in Settings. They are stored in the app's private storage and added to every prompt.
- **Document chat**: attach a PDF, DOCX/PPTX/XLSX, Markdown or text file. A keyword retriever
  scores the chunks and only the most relevant excerpts are sent to the model, so a small context
  window still works. Scanned PDFs are read with an offline OCR model, and Office text is parsed
  straight out of the OOXML archive.
- **Voice**: dictation through the system speech recogniser, and read-aloud replies through the
  phone's offline text-to-speech engine.
- **Context summarisation**: turns that no longer fit the context window are compressed into a short
  summary instead of disappearing.
- **Downloads** in a foreground service with a live progress notification and a cancel action.
- Vision prompts for multimodal models, markdown rendering, source chips, gallery, chat export.

See [`docs/CHATGPT-COMPARISON.md`](docs/CHATGPT-COMPARISON.md) for a feature-by-feature comparison
with ChatGPT and an honest list of what a phone cannot do.

## Build

```bash
./gradlew :app:assembleRelease
```

Run the unit tests (scheduler maths, CLIP tokenisation, chat tool handling):

```bash
./gradlew :app:testDebugUnitTest
```

CI builds the app and runs the tests on every push. Release builds are signed with a real upload key
when `keystore.properties` exists next to this README (the keystore itself is never committed), and with
the debug key otherwise so a fresh clone can still side-load the APK.

Outputs one APK per ABI in `app/build/outputs/apk/release/`:

| APK | Size |
| --- | --- |
| `app-arm64-v8a-release.apk` | ~94 MB (use this on any modern phone) |
| `app-armeabi-v7a-release.apk` | ~53 MB (older 32-bit phones) |
| `app-x86_64-release.apk` | ~112 MB (emulators) |

The release build is R8-minified and resource-shrunk, signed with the debug key so it can be
side-loaded directly. The previous universal debug APK was 284 MB because it carried native
libraries for four architectures.

Requires JDK 17+, Android SDK 35, and a device on Android 8.0 (API 26) or newer.

## Getting models

Open **Models**, pick a curated entry and tap Get. Start with **Qwen3 0.6B · tiny** (340 MB).
Model files are stored in the app's private `files/models` directory and are listed in the app's
own catalogue; nothing is bundled in the APK.

For images, open **Images** and download **DreamShaper LCM** (~2 GB). fp32 is recommended: ONNX
Runtime's CPU execution provider does not implement the fp16 convolution nodes used by the smaller
exports. Phones need 6 GB+ of RAM for image generation.

## Notes

- The app unloads the chat model while an image is rendering (and the image model while chatting)
  so two multi-gigabyte models are never resident at once.
- `./gradlew :app:assembleDebug` also produces per-ABI debug APKs.

## License

[MIT](LICENSE).
