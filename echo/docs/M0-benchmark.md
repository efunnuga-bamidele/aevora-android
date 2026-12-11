# M0 — Real model speed on the POCO X7

Date: 1 Dec 2026. Device: POCO X7 (24095PCADG), Dimensity 7300 Ultra (MT6878), Android 16 /
HyperOS 3.0, connected over USB, screen on, battery 99%.

**Measuring stick:** llama.cpp `llama-bench` (commit b9073e5), built with the Android NDK 28.2 for
`armv8.2-a+dotprod+fp16`, CPU only. Used temporarily to measure the hardware; ECHO's own engine
replaces it in the integrated build (workstream W1). Test files were removed from the phone afterwards.

"Tokens" ≈ ¾ of a word in English. Reading aloud is roughly 3 words/s; comfortable chat reading
is ~5–8 tokens/s.

## Results

| Model | File size | Test | Speed (tokens/s) |
|---|---|---|---|
| Llama 3.2 3B, Q4_K_M | 1.87 GiB | Reading a 128-token prompt | 21–26 |
| | | Writing (generation), 4 threads, big cores pinned | 4.5 |
| | | Writing, 4 threads, OS scheduling | **5.1** |
| | | Writing, 3 threads, big cores pinned | 5.4 |
| | | Writing, 8 threads | 4.2 |
| | | **Sustained:** 5 × 256 tokens back to back (~4 min) | **5.3 ± 0.1** — no throttling |
| Qwen3.5 4B, Q4_K_M | 2.46 GiB | Reading a 512-token prompt | 18.0 |
| | | Writing 128 tokens | **3.75** |
| | | Reading 512 tokens with 2,048 tokens already in context | 19.1 |
| | | Writing 128 tokens with 2,048 tokens already in context | 3.5 |
| Qwen3 8B, Q4_K_M | 4.68 GiB | Not run (download ~10 h on current connection) | **~2.0 estimated** |

Battery temperature rose from 33 °C to 39 °C over the whole session. No slowdown was measured.

## What the numbers mean

1. **Writing speed is limited by memory bandwidth, not compute.** Both models move ~9–10 GiB/s of
   weights per second (size × tokens/s). So writing speed ≈ 9.5 ÷ model size in GiB. This is what
   the 8B estimate is based on.
2. **More threads don't help writing.** 3–4 threads is the sweet spot; 8 is slower (the small cores
   hold the big ones back). The engine should use 3–4 threads for writing.
3. **Long context barely hurts the 4B** (3.75 → 3.5 tokens/s at 2k context).
4. **Heat is not a problem** at this load for a few minutes.

## Design consequences (proposed — not yet AGREED)

| Decision | Proposal | Why |
|---|---|---|
| Brain-S size | **~3B** (≈5 tokens/s) instead of 4B (≈3.7) | 4B is below comfortable chat speed on this chip |
| Brain-L on the phone | Keep as the offline fallback ("slow but private") and for overnight jobs. *(Superseded: "think harder" no longer goes to a PC — see ARCHITECTURE 3.2a; it goes to a cloud brain when the network allows.)* | 8B ≈ 2 tokens/s is too slow for conversation |
| Speculative decoding | Moves from "nice to have" to **required in the engine (W1)** | A tiny draft model can raise effective writing speed without more bandwidth |
| Quantization | Test ~3-bit formats for Brain-S in the engine (W1) | Smaller file = proportionally faster writing, if quality holds |
| GPU (Vulkan) | Measure in the engine (W1) | Untested here; mainly helps prompt reading, likely not writing (same memory) |
| Short replies by default | Voice replies start speaking after the first sentence | Hides the writing speed behind speech |

## Not covered

- GPU and NPU: CPU only was tested.
- The 8B model: estimated, not measured.
- Long sustained use (30+ minutes), and speed with other apps open.
- Answer *quality*: speed only.

## Shipped runtime spot check, 2 December 2026

The installed Android `llama-completion` b12904 runtime processed the same short bicycle-torque prompt on the POCO X7. Each model ran once with four CPU threads, a 1,024-token context, no warm-up and a fixed 64-token output. The rates below are the native generation timings over 63 evaluation runs per model. These figures exclude model loading, the app UI and speech.

| Installed model | Generation (tokens/s) |
|---|---:|
| Qwen3 0.6B Q8_0 | 10.04 |
| Llama 3.2 3B Q4_K_M | 4.00 |
| Qwen3.5 4B Q4_K_M | 2.92 |

The new catalogue entries require their own runs. This comparison measures these model and quantisation combinations on the device. Download host is outside the timed path.

## In-app spot check, 2 December 2026

The POCO X7 ran ECHO’s model-card benchmark once with Qwen3 0.6B Q8_0. The fixed bicycle-drivetrain prompt used the model’s chat template, four CPU threads, a 1,024-token context, no warm-up and 48 generated tokens. The app observed **16.59 tokens/s decoding**, **1.828 s to first visible text** and **4.830 s total**. The latency includes process start and model loading. The run excluded speech. Instrumentation cancelled a second run and verified that it retained the completed result.

## Compact-model comparison, 2 December 2026

In a separate POCO X7 run using the installed `llama-completion`, each model received the same prompt: “Explain bicycle crank torque and cadence, using an engineering example.” Four CPU threads, a 1,024-token context and a fixed 64 generated tokens were used, with no warm-up. These single-run native decoding results exclude loading and UI time.

| Installed model | Generation (tokens/s) |
|---|---:|
| Qwen3 0.6B Q8_0 | 16.61 |
| Qwen3.5 0.8B Q4_K_M | 15.56 |
| Gemma 3 1B | 13.32 |
| Llama 3.2 3B Q4_K_M | 4.49 |
| Qwen3.5 4B Q4_K_M | 3.66 |

## Installed-model matrix, 2 December 2026

The authorised POCO X7 completed one run for each of its 19 installed text models using `python android/test_device.py --benchmark-matrix`. Runs used the shipped CPU engine, four threads, a 1,024-token context, no warm-up and 48 generated tokens. The runner used the same fixed bicycle-drivetrain question and each model’s chat template. The screen stayed on and the phone was connected over USB.

First text and total time include process startup and model loading. Decoding rate comes from the engine’s evaluation timings. The battery sensor reported 35.0 °C before the matrix and 38.0 °C afterwards. Android reported thermal status `0` at the end of each run. No battery drain, quality, speech or image performance was measured.

| Installed model | Weights (GB) | Decode (tokens/s) | First visible text (s) | Total (s) |
|---|---:|---:|---:|---:|
| Qwen3 0.6B | 0.64 | 14.67 | 2.14 | 5.55 |
| Qwen3.5 0.8B | 0.53 | 14.57 | 3.29 | 6.79 |
| LFM2.5 1.2B Thinking | 0.73 | 13.70 | None within test | 6.61 |
| Google Gemma 3 1B | 0.81 | 13.37 | 3.22 | 6.95 |
| Qwen2.5 Coder 1.5B Instruct | 1.12 | 10.33 | 5.72 | 10.57 |
| DeepSeek R1 Distill 1.5B | 1.12 | 10.06 | 5.69 | 10.66 |
| LFM3 1.7B | 1.10 | 9.19 | 5.26 | 10.74 |
| Qwen2.5 1.5B Instruct | 1.12 | 8.94 | 5.90 | 11.46 |
| SmolLM2 1.7B Instruct | 1.06 | 8.67 | 4.42 | 10.10 |
| Qwen2.5 Math 1.5B Instruct | 0.99 | 8.28 | 4.37 | 10.34 |
| Qwen3.5 2B | 1.28 | 6.58 | 7.33 | 14.87 |
| Google Gemma 4 E2B | 2.84 | 6.53 | 7.50 | 15.30 |
| Qwen2.5 Coder 3B Instruct | 2.10 | 6.02 | 10.51 | 18.75 |
| Qwen3 1.7B | 1.83 | 5.15 | 8.33 | 17.84 |
| Llama 3.2 3B | 2.02 | 4.81 | 9.98 | 20.24 |
| Ministral 3B Instruct | 2.15 | 4.66 | 11.32 | 21.97 |
| Microsoft Phi-4 Mini 3.8B | 2.49 | 3.94 | 11.90 | 24.38 |
| Qwen3.5 4B | 2.65 | 3.44 | 14.38 | 28.64 |
| Google Gemma 4 E4B | 4.59 | 2.87 | 18.93 | 36.19 |

The two locally installed Ollama text models were represented by Llama 3.2 3B and Qwen3.5 4B. Nomic Embed Text was outside this generation test because it produces embeddings, and GPT-OSS 120B Cloud was an Ollama cloud entry. Media projectors were also outside the text benchmark.
