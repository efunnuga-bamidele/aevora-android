# POCO X7 text model benchmark

## Repeated Qwen3.5 4B requests, 5 December 2026

Reproduce with `python android/test_device.py --benchmark-matrix --benchmark-model QWEN_4B --benchmark-repeats 6`. Six back-to-back 48-token runs on USB power took 123.37 seconds in total. The battery sensor rose from 36.0 °C to 37.0 °C. Android thermal status was 0 after every run.

| Run | Decode (tokens/s) | First visible text (s) | Total (s) | Battery sensor (°C) |
|---|---:|---:|---:|---:|
| 1 | 4.10 | 10.29 | 22.24 | 36.0 |
| 2 | 4.01 | 7.12 | 19.30 | 36.0 |
| 3 | 3.93 | 7.36 | 19.87 | 37.0 |
| 4 | 4.34 | 9.47 | 20.76 | 37.0 |
| 5 | 4.39 | 9.26 | 20.47 | 37.0 |
| 6 | 4.43 | 9.53 | 20.64 | 37.0 |

This short, plugged-in test leaves long-run heat, battery drain and the moderate-heat thread policy's effect open.

Measured on 4 December 2026 using `python android/test_device.py --benchmark-matrix`. All 19 installed text models completed the same four-thread CPU test with a 48-token budget, 1024-token context and fixed seed. The prompt asked how a bicycle crank turns its rear wheel. The battery sensor read 38.0 °C at both endpoints and Android reported thermal status 0 after each test. The regular APK was restored and launched.

This is one sequential pass. Decode speed, elapsed time and first visible text measure different things. The result doesn't measure answer quality, audio or image speed, battery life or sustained performance.

| Model | Weights (GB) | Decode (tokens/s) | First visible text (s) | Total (s) |
|---|---:|---:|---:|---:|
| Qwen3.5 0.8B | 0.53 | 20.33 | 3.81 | 6.33 |
| Qwen3 0.6B | 0.64 | 18.73 | 2.86 | 5.59 |
| LFM2.5 1.2B Thinking | 0.73 | 17.60 | No visible text | 6.03 |
| Google Gemma 3 1B | 0.81 | 11.89 | 3.66 | 7.82 |
| DeepSeek R1 Distill 1.5B | 1.12 | 11.77 | 5.31 | 9.56 |
| Qwen2.5 1.5B Instruct | 1.12 | 11.36 | 5.72 | 10.16 |
| LFM3 1.7B | 1.10 | 10.92 | 5.61 | 10.31 |
| Qwen2.5 Coder 1.5B Instruct | 1.12 | 10.60 | 5.59 | 10.31 |
| Qwen2.5 Math 1.5B Instruct | 0.99 | 10.13 | 5.51 | 10.42 |
| SmolLM2 1.7B Instruct | 1.06 | 9.87 | 5.08 | 10.07 |
| Qwen3.5 2B | 1.28 | 9.21 | 6.79 | 12.28 |
| Google Gemma 4 E2B | 2.84 | 7.54 | 7.96 | 14.70 |
| Qwen3 1.7B | 1.83 | 6.83 | 6.85 | 14.13 |
| Qwen2.5 Coder 3B Instruct | 2.10 | 6.21 | 9.40 | 17.38 |
| Llama 3.2 3B | 2.02 | 5.98 | 10.98 | 19.39 |
| Ministral 3B Instruct | 2.15 | 5.67 | 10.54 | 19.32 |
| Microsoft Phi-4 Mini 3.8B | 2.49 | 4.53 | 11.72 | 22.65 |
| Qwen3.5 4B | 2.65 | 4.13 | 13.60 | 25.52 |
| Google Gemma 4 E4B | 4.59 | 3.72 | 18.35 | 31.81 |
