"""Run ECHO instrumentation on the authorised POCO X7 and restore the regular APK."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import sys
import time
import wave
from xml.etree import ElementTree

from build import OUT, PACKAGE, ROOT, SDK, provision_file, run


AUDIO_FIXTURE = "cache/echo-gemma-audio-fixture.wav"
CHAT_PREFS = "shared_prefs/Chat.xml"
TEST_PREFS = {"model", "historyModel", "enabledModels", "modelAuto", "readAloud", "saveHistory", "allowScreenshots"}


def read_chat_settings(adb):
    state = subprocess.run([str(adb), "exec-out", "run-as", PACKAGE, "cat", CHAT_PREFS],
                           check=False, capture_output=True)
    if state.returncode:
        if b"No such file or directory" in state.stderr + state.stdout:
            return ElementTree.Element("map")
        raise RuntimeError("Could not snapshot ECHO chat settings.")
    return ElementTree.fromstring(state.stdout)


def restore_test_settings(adb, original):
    if original is None:
        return
    current = read_chat_settings(adb)
    before = {item.get("name"): item for item in original if item.get("name") in TEST_PREFS}
    after = {item.get("name"): item for item in current if item.get("name") in TEST_PREFS}

    def comparable(values):
        return {key: (node.tag, node.get("value"), node.text if node.tag == "string" else None,
                      frozenset(child.text for child in node)) for key, node in values.items()}

    if comparable(before) == comparable(after):
        return
    for item in after.values():
        current.remove(item)
    current.extend(before.values())
    run(adb, "shell", "am", "force-stop", PACKAGE)
    subprocess.run([str(adb), "shell", "-T", "run-as", PACKAGE,
                    "sh -c 'umask 077; mkdir -p shared_prefs && cat > shared_prefs/Chat.xml.echo-test-restore && mv shared_prefs/Chat.xml.echo-test-restore shared_prefs/Chat.xml'"],
                   input=ElementTree.tostring(current, encoding="utf-8", xml_declaration=True), check=True)
    print("Restored the original chat settings after device testing.", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--ui-only", action="store_true", help="check the composer, settings, model library and avatar UI")
    modes.add_argument("--memory-only", action="store_true")
    modes.add_argument("--routine-handoff-only", action="store_true", help="reproduce the Settings-to-Clock routine without drafting steps")
    modes.add_argument("--plan-only", action="store_true", help="test manual and local-model action plan and routine reviews")
    modes.add_argument("--vision-only", action="store_true")
    modes.add_argument("--reasoning-only", action="store_true", help="run an explicit local Think harder turn")
    modes.add_argument("--screen-only", action="store_true", help="test two on-device app-screen questions")
    modes.add_argument("--with-vision", action="store_true", help="run all standard suites and the vision check")
    modes.add_argument("--with-screen", action="store_true", help="run the standard suites and app-screen questions")
    modes.add_argument("--audio-only", type=Path, metavar="WAV", help="test a WAV speaking the expected word with Gemma 4 E2B")
    modes.add_argument("--media-matrix", type=Path, metavar="WAV", help="test photos on Qwen and both Gemmas, and audio on both Gemmas")
    modes.add_argument("--benchmark-matrix", action="store_true", help="measure every installed text model on the POCO X7")
    parser.add_argument("--benchmark-model", help="limit the benchmark matrix to one ChatModel identifier")
    parser.add_argument("--benchmark-repeats", type=int, default=1,
                        help="run the selected benchmark model 1–12 times without an idle gap")
    parser.add_argument("--media-model", choices=("QWEN_4B", "GEMMA4_E2B", "GEMMA4_E4B"),
                        help="select one model with --vision-only or --audio-only")
    parser.add_argument("--audio-word", default="marigold", help="expected spoken word (default: marigold)")
    args = parser.parse_args()
    clip_path = args.audio_only or args.media_matrix
    if clip_path and not (args.audio_word.isascii() and args.audio_word.isalpha()):
        parser.error("--audio-word must be one word using the English alphabet")
    if args.media_model and not (args.vision_only or args.audio_only):
        parser.error("--media-model needs --vision-only or --audio-only")
    if args.audio_only and args.media_model == "QWEN_4B":
        parser.error("Qwen3.5 4B supports only photos in ECHO")
    if args.benchmark_model and not args.benchmark_matrix:
        parser.error("--benchmark-model needs --benchmark-matrix")
    if not 1 <= args.benchmark_repeats <= 12 or (args.benchmark_repeats != 1 and not args.benchmark_model):
        parser.error("--benchmark-repeats must be 1–12 and repeated runs need --benchmark-model")

    adb = SDK / "platform-tools/adb.exe"
    model = subprocess.check_output([adb, "shell", "getprop", "ro.product.model"], text=True).strip()
    if model != "24095PCADG":
        raise RuntimeError("The authorised POCO X7 was not detected. Set ANDROID_SERIAL if multiple devices are connected.")
    if clip_path:
        with wave.open(str(clip_path), "rb") as audio:
            if not 0 < audio.getnframes() <= 30 * audio.getframerate() or clip_path.stat().st_size > 8_000_000:
                raise ValueError("Use a readable WAV up to 30 seconds and under 8 MB.")

    installed = subprocess.run([str(adb), "shell", "pm", "path", PACKAGE], capture_output=True, check=False)
    original_settings = read_chat_settings(adb) if installed.stdout.startswith(b"package:") else None
    timestamp = ("--build-timestamp", str(int(time.time())))
    run(sys.executable, ROOT / "build.py", *timestamp)
    run(sys.executable, ROOT / "build.py", "--device-checks", *timestamp)
    run(adb, "install", "--no-incremental", "-r", OUT / "Aevora-checks.apk")
    try:
        if args.benchmark_matrix:
            options = ["-e", "benchmark_model", args.benchmark_model] if args.benchmark_model else []
            if args.benchmark_repeats > 1:
                options += ["-e", "benchmark_repeats", str(args.benchmark_repeats)]
            command = [adb, "shell", "am", "instrument", "-w", *options, f"{PACKAGE}/.ModelBenchmarkChecks"]
            timeout = 150 * args.benchmark_repeats if args.benchmark_model else 2400
            output = subprocess.check_output(command, text=True, timeout=timeout)
            print(output, end="", flush=True)
            if "INSTRUMENTATION_CODE: -1" not in output.splitlines():
                raise RuntimeError("One or more installed model benchmarks did not complete.")
            return
        if clip_path:
            with clip_path.open("rb") as clip:
                expected = hashlib.file_digest(clip, "sha256").hexdigest()
            run(adb, "shell", "run-as", PACKAGE, "mkdir", "-p", "cache")
            provision_file(adb, clip_path, AUDIO_FIXTURE, expected)
        if args.media_matrix:
            suites = [("DeviceChecks", "vision_only", media, 240)
                      for media in ("QWEN_4B", "GEMMA4_E2B", "GEMMA4_E4B")]
            suites += [("DeviceChecks", "audio_only", media, 240) for media in ("GEMMA4_E2B", "GEMMA4_E4B")]
        elif args.audio_only:
            suites = [("DeviceChecks", "audio_only", args.media_model or "GEMMA4_E2B", 240)]
        elif args.vision_only:
            suites = [("DeviceChecks", "vision_only", args.media_model or "QWEN_4B", 240)]
        elif args.reasoning_only:
            suites = [("DeviceChecks", "reasoning_only", None, 240)]
        elif args.screen_only:
            suites = [("DeviceChecks", "screen_only", "QWEN_4B", 330)]
        elif args.memory_only:
            suites = [("MemoryDeviceChecks", None, None, 120)]
        elif args.ui_only:
            suites = [("DeviceChecks", "ui_only", None, 120)]
        elif args.routine_handoff_only:
            suites = [("DeviceChecks", "routine_handoff_only", None, 120)]
        elif args.plan_only:
            suites = [("DeviceChecks", "plan_only", None, 315)]
        else:
            suites = [("MemoryDeviceChecks", None, None, 120), ("DeviceChecks", None, None, 475)]
            if args.with_vision:
                suites.append(("DeviceChecks", "vision_only", "QWEN_4B", 240))
            if args.with_screen:
                suites.append(("DeviceChecks", "screen_only", "QWEN_4B", 330))
        failed = []
        for suite, mode, media, timeout in suites:
            flags = ["-e", mode, "true"] if mode else []
            if mode == "audio_only":
                flags += ["-e", "audio_word", args.audio_word]
            if media:
                flags += ["-e", "media_model", media]
                print(f"Checking {media} {mode.removesuffix('_only')}", flush=True)
            command = [adb, "shell", "am", "instrument", "-w", *flags, f"{PACKAGE}/.tests.{suite}"]
            output = subprocess.check_output(command, text=True, timeout=timeout)
            print(output, end="", flush=True)
            if "INSTRUMENTATION_CODE: -1" not in output.splitlines():
                failed.append(f"{media} {mode}" if media else suite)
                if not args.media_matrix:
                    break
        if failed:
            raise RuntimeError("Handset checks failed for " + ", ".join(failed))
    finally:
        if clip_path:
            subprocess.run([adb, "shell", "run-as", PACKAGE, "rm", "-f", AUDIO_FIXTURE], check=False)
        run(adb, "install", "--no-incremental", "-r", OUT / "Aevora-debug.apk")
        try:
            restore_test_settings(adb, original_settings)
        finally:
            run(adb, "shell", "am", "start", "-W", "-n", f"{PACKAGE}/.Chat")


if __name__ == "__main__":
    main()
