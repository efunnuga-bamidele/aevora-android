# ECHO native engine

The first CPU kernels quantise groups of 32 floats with a symmetric per-group scale, then compute Q4-by-Q8 and Q8-by-Q8 dot products. The scalar implementation is the baseline. On Android ARM64, a baseline build uses the same layout and selects NEON `sdot` only when the operating system reports `HWCAP_ASIMDDP`. The accelerated functions have their own compiler target, so the surrounding binary can run on baseline ARM64. These group structs are in-memory types. The model container uses the explicit serialisation below.

Matrix projection packs an activation vector into Q8 groups once, zero-pads the final group, and reuses the groups across each row of Q4 or Q8 weights. The caller supplies the input, output and scratch buffers. The projection checks the matrix shape before touching the output and accumulates each row in double precision.

## Run the numerical checks on Android

From the project directory in PowerShell, with the Android NDK installed:

```powershell
$ndk = Join-Path $env:LOCALAPPDATA 'Android/Sdk/ndk/28.2.13676358/toolchains/llvm/prebuilt/windows-x86_64/bin/clang++.exe'
& $ndk --target=aarch64-linux-android31 -march=armv8-a -O2 -std=c++17 -Wall -Wextra -Werror -static-libstdc++ -Iengine engine/quantisation.cpp engine/tests/quantisation_test.cpp -o android/build/echo-quant-test
```

Push the executable to a temporary path with ADB, run it there, and remove it after the check. Pass `1` to the test executable to require the accelerated path or `0` to require the portable path. Rebuild with `-DECHO_PORTABLE_CPU` and pass `0` to verify the portable path on a handset that also supports acceleration. The current Android app continues to run its existing engine. Metadata schema and checksum verification, tensor decoding, the model decoder and app integration remain open.
## ECHO v1 container reader

The draft encoding below extends the layout in [the engine contract](../docs/CONTRACTS.md#31-echo-file-format-v1). All multibyte values use little-endian order.

- Four ASCII bytes spell ECHO, followed by version (u32), metadata length (u64) and the UTF-8 JSON metadata bytes.
- The tensor table starts with a count (u32), followed by entries with name length (u16), type (u8), rank (u8), a reserved zero (u32), absolute file offset (u64), size (u64), one u64 per dimension, and the name bytes. Names use printable ASCII without spaces.
- Types 1, 2 and 3 mean f32, Q4 and Q8. Quantised rows round their final dimension up to groups of 32. Each group stores a binary32 scale followed by 16 packed bytes for Q4 or 32 signed bytes for Q8.
- Tensor offsets are 64-byte aligned. The tensor region begins at the first 64 KiB boundary at or after the table end.

ModelFile gives read-only byte views and rejects invalid sizes, overflows, duplicate names, overlaps and misaligned tensors. Its byte budget covers the mapped file length. The metadata view is opaque to this reader. The model manager must keep mapped files immutable and authenticate their content before use. Build the container test with the same NDK flags above, using engine/model_file.cpp and engine/tests/model_file_test.cpp, then pass a fresh temporary fixture path when running it.
