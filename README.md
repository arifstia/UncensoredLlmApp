# Uncensored LLM Android App

Local LLM inference app for Android (Samsung S23 Ultra optimized) using **llama.cpp** via **Llama Bro** (llama-server core in-process).

## Features

- **100% Local** — No internet required after model download
- **Uncensored Models** — Pre-configured catalog of Dolphin, Zephyr, Gemma Abliterated, Qwen Abliterated, Phi-3.5, OpenChat, Mistral
- **GPU Acceleration** — Vulkan backend on Adreno 740 (Snapdragon 8 Gen 2)
- **Streaming Chat** — Token-by-token response rendering
- **Model Management** — Download, delete, switch models in-app
- **Custom System Prompts** — Full control over model behavior
- **Sampling Presets** — Creative / Balanced / Precise / Deterministic
- **WorkManager Downloads** — Background downloads survive app kill, show progress notification

## Requirements

- Android 9+ (API 28)
- **Samsung S23 Ultra** (8GB or 12GB RAM recommended)
- ~5-8 GB free storage for models
- Internet only for initial model download

## Building

```bash
# 1. Open in Android Studio (Ladybug | 2024.2.1+)
# 2. Let Gradle sync (downloads Llama Bro from Maven Central)
# 3. Connect S23 Ultra via USB (USB Debugging on)
# 4. Run ▶
```

**Or command line:**
```bash
cd UncensoredLlmApp
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Model Catalog (Pre-configured)

| Model | Size (Q4_K_M) | RAM Needed | License | Best For |
|-------|---------------|------------|---------|----------|
| **Dolphin 2.9 Llama 3 8B** | 4.7 GB | 8 GB+ | Llama 3 Community | General chat, reasoning, coding |
| **Zephyr 7B Beta** | 4.1 GB | 8 GB+ | MIT | Helpful, no-refusal style |
| **Gemma 2 9B Abliterated** | 5.5 GB | 12 GB recommended | Apache 2.0 | Strong base, open license |
| **Qwen 2.5 7B Abliterated** | 4.3 GB | 8 GB+ | Apache 2.0 | Multilingual, coding |
| **Phi-3.5 Mini** | 2.3 GB | 8 GB+ | MIT | Fast, small, strong reasoning |
| **OpenChat 3.5 7B** | 4.1 GB | 8 GB+ | Apache 2.0 | High MT-Bench, few-shot |
| **Mistral 7B Instruct v0.3** | 4.1 GB | 8 GB+ | Apache 2.0 | Solid base, add custom system prompt |

> **8GB RAM devices:** Use Phi-3.5 Mini, Zephyr, OpenChat, Mistral, Qwen 7B. Dolphin 8B and Gemma 9B will be tight (may OOM with long context).
> **12GB RAM devices:** All models work comfortably.

## Usage

1. **First launch:** App shows default model (Dolphin 2.9 8B) — tap **Download** in model picker (☰ menu)
2. **Wait for download** (progress dialog, keeps running in background)
3. **Model loads automatically** after download — banner shows "Loaded"
4. **Chat** — type message, hit send, watch tokens stream
5. **Switch models** — open model picker (download icon), select another, download if needed
6. **Settings** (gear icon) — change system prompt, sampling preset, clear chat

## Technical Details

- **Engine:** `Llama Bro` (llama.cpp / llama-server core, in-process)
- **Backend:** Vulkan (`GGML_VULKAN=ON`) → Adreno 740 GPU
- **Quantization:** GGUF Q4_K_M (best quality/size/speed balance)
- **Context:** 8192 tokens default (adjustable in `LlmEngine.kt`)
- **Threads:** Auto (all CPU cores) + GPU offload (`n_gpu_layers = -1`)
- **Flash Attention:** Enabled

## Customization

### Add More Models
Edit `ModelCatalog.kt` — add new `ModelInfo` entries with correct:
- `repoId` (Hugging Face repo, e.g. `bartowski/Model-GGUF`)
- `filename` (exact GGUF filename)
- `promptTemplate` (match model's chat format)
- `sizeBytes` (for progress calculation)

### Adjust Context Window
In `ModelManager.defaultParams()`:
```kotlin
ctxSize = 8192  // Increase for longer conversations (uses more RAM)
```

### Enable Mirostat Sampling
In `LlmEngine.generateStream()`:
```kotlin
mirostat = 2,
mirostatTau = 5.0f,
mirostatEta = 0.1f,
```

## License

- **App code:** MIT
- **llama.cpp / Llama Bro:** MIT / Apache-2.0
- **Models:** Respect each model's license (Llama 3 Community, Apache 2.0, MIT, etc.)
- **No warranty.** Personal use only.

## Troubleshooting

| Issue | Fix |
|-------|-----|
| App crashes on model load | Reduce `ctxSize` in `ModelManager.kt`, close other apps |
| OOM / killed by system | Use smaller model (Phi-3.5 Mini, Qwen 7B), enable swap (root) |
| Slow generation | Ensure `nGpuLayers = -1`, check Vulkan validation in logcat |
| Download fails | Check internet, try different model (some HF repos rate-limit) |
| Model speaks wrong language | Adjust system prompt, verify prompt template matches model |

## Logs

```bash
adb logcat -s "LlmEngine" "ModelManager" "MainViewModel" "UncensoredLlm"
```

---

**Built for Samsung S23 Ultra (Snapdragon 8 Gen 2 / Adreno 740).**  
Works on other ARM64 Android devices with Vulkan support.