"""Build the arm64 debug APK and optionally install it on the authorised POCO X7."""
import argparse
import base64
import hashlib
import os
from pathlib import Path
import re
import subprocess
import tarfile
import tempfile
import time
import urllib.request
import uuid
import zipfile

ROOT = Path(__file__).resolve().parent
OUT = ROOT / "build"
HOME = Path.home()
SDK = Path(os.environ.get("ANDROID_HOME", HOME / "Android/sdk"))
JAVA = Path(os.environ.get("JAVA_HOME", HOME / "java/17.0.13+11")) / "bin"
TOOLS = SDK / "build-tools/35.0.0"
PLATFORM = SDK / "platforms/android-35/android.jar"
RUNTIME_HASH = "c1482bfb3f809f85806a020eeac01d8c8f946e1a884b4ae42f1337e0f103bc1e"
MODEL_HASH = "dde5aa3fc5ffc17176b5e8bdc82f587b24b2678c6c66101bf7da77af9f7ccdff"
USB_MODELS = {
    "everyday.gguf": MODEL_HASH,
    "qwen35.gguf": "a9d0a3e1d8c91732a3812becd31f8d4a8ff57414903f226306069f0437e2ac50",
    "qwen35-vision.gguf": "e56a899b1540860385465756dd308c84417410b94dbc1c380adffd20a921ca60",
}
PACKAGE = "org.aevora.pocket"


def run(*args):
    subprocess.run([str(arg) for arg in args], check=True)


def canonical_json_jar():
    name = "java-json-canonicalization-1.1.jar"
    path = OUT / name
    expected = "ed12a01f28d147898312963a1f704e90290b67a61f34fa3a761f41c134f4e691"
    if path.exists() and hashlib.sha256(path.read_bytes()).hexdigest() == expected:
        return path
    url = "https://repo.maven.apache.org/maven2/io/github/erdtman/java-json-canonicalization/1.1/" + name
    with urllib.request.urlopen(url, timeout=20) as response:
        data = response.read(64 * 1024)
    if hashlib.sha256(data).hexdigest() != expected:
        raise ValueError("Canonical JSON JAR checksum mismatch")
    OUT.mkdir(exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=OUT, delete=False) as temporary:
        temporary.write(data)
    Path(temporary.name).replace(path)
    return path


def device_checksum(adb, path):
    result = subprocess.run([adb, "shell", "run-as", PACKAGE, "sha256sum", path],
                            capture_output=True, text=True)
    return result.stdout.split()[0] if result.returncode == 0 and result.stdout.strip() else None


def provision_file(adb, local, destination, expected):
    if not re.fullmatch(r"(?:files|cache)/[A-Za-z0-9][A-Za-z0-9._-]*", destination):
        raise ValueError("Invalid app-private destination")
    name = destination.split("/", 1)[1]
    if device_checksum(adb, destination) == expected:
        print(f"{name} already verified on-device.", flush=True)
        return
    with local.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != expected:
            raise ValueError(f"PC checksum mismatch for {name}")
        source.seek(0)
        temporary = destination + ".usb-part-" + uuid.uuid4().hex
        try:
            # ASCII avoids the Windows adb stdin path treating a model's 0x1a byte as EOF.
            with subprocess.Popen([adb, "shell", "-T", "run-as", PACKAGE, "sh", "-c",
                                   f"'base64 -d > {temporary}'"], stdin=subprocess.PIPE) as transfer:
                with transfer.stdin as stream:
                    for chunk in iter(lambda: source.read(3 * 262144), b""):
                        stream.write(base64.b64encode(chunk) + b"\n")
                if transfer.wait() != 0:
                    raise ValueError(f"USB transfer failed for {name}")
            if device_checksum(adb, temporary) != expected:
                raise ValueError(f"USB checksum mismatch for {name}")
            run(adb, "shell", "run-as", PACKAGE, "mv", temporary, destination)
            print(f"{name} copied and verified on-device.", flush=True)
        finally:
            subprocess.run([adb, "shell", "run-as", PACKAGE, "rm", "-f", temporary], check=False)


def provision_cached_models(adb):
    blobs = Path(os.environ.get("OLLAMA_MODELS", HOME / ".ollama/models")) / "blobs"
    run(adb, "shell", "run-as", PACKAGE, "mkdir", "-p", "files")
    for name, expected in USB_MODELS.items():
        local = blobs / ("sha256-" + expected)
        destination = f"files/{name}"
        if local.is_file():
            provision_file(adb, local, destination, expected)
        elif device_checksum(adb, destination) == expected:
            print(f"{name} already verified on-device.", flush=True)
        else:
            print(f"{name} is absent from the PC cache. Import it later from Model settings.", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--install", action="store_true")
    parser.add_argument("--device-checks", action="store_true")
    parser.add_argument("--build-timestamp", type=int, default=int(time.time()),
                        help="use a shared Unix timestamp when building an APK pair")
    opts = parser.parse_args()
    OUT.mkdir(exist_ok=True)
    os.environ["JAVA_HOME"] = str(JAVA.parent)
    os.environ["PATH"] = str(JAVA) + os.pathsep + os.environ["PATH"]
    runtime = Path(os.environ.get("TEMP", str(OUT))) / "echo-m0/llama-b12904-checked.tar.gz"
    if not runtime.exists():
        runtime = OUT / "llama-b12904.tar.gz"
        if not runtime.exists():
            urllib.request.urlretrieve("https://github.com/ggml-org/llama.cpp/releases/download/b12904/llama-b12904-bin-android-arm64.tar.gz", runtime)
    if hashlib.sha256(runtime.read_bytes()).hexdigest() != RUNTIME_HASH:
        raise ValueError("llama.cpp archive checksum mismatch")
    canonical_jar = canonical_json_jar()
    manifest = ROOT/"AndroidManifest.xml"
    sources = sorted((ROOT/"src").rglob("*.java"))
    if opts.device_checks:
        checks = ("tests.DeviceChecks", "tests.MemoryDeviceChecks", "ModelBenchmarkChecks")
        sources.extend(ROOT/"test"/f"{check.rsplit('.', 1)[-1]}.java" for check in checks)
        sources.extend(ROOT/"test"/name for name in ("MemorySnapshotChecks.java", "ScreenCaptureProbe.java"))
        runners = "\n".join(
            f'<instrumentation android:name="{PACKAGE}.{check}" android:targetPackage="{PACKAGE}"/>'
            for check in checks
        )
        manifest = OUT/"AndroidManifest.xml"
        share_fixture = ('<provider android:name="org.aevora.pocket.tests.DeviceChecks$ShareFixture" '
                         'android:authorities="org.aevora.pocket.test-share" android:exported="false"/>')
        screen_probe = ('<activity android:name=".ScreenCaptureProbe" android:exported="true" '
                        'android:permission="android.permission.DUMP" android:excludeFromRecents="true"/>')
        manifest.write_text((ROOT/"AndroidManifest.xml").read_text()
            .replace("</application>", share_fixture + "\n" + screen_probe + "\n</application>")
            .replace("</manifest>", runners + "\n</manifest>"))
    with tempfile.TemporaryDirectory(prefix="echo-javac-", dir=OUT, ignore_cleanup_errors=True) as classes:
        run(JAVA/"javac.exe", "-encoding", "UTF-8", "-source", "8", "-target", "8", "-classpath",
            os.pathsep.join(map(str, (PLATFORM, canonical_jar))), "-d", classes, *sources)
        run(JAVA/"jar.exe", "cf", OUT/"classes.jar", "-C", classes, ".")
    run(TOOLS/"d8.bat", "--min-api", "31", "--lib", PLATFORM, "--output", OUT, OUT/"classes.jar", canonical_jar)
    raw = OUT / "unsigned.apk"
    # The updater compares minutes since 2026. A handset test pair uses one timestamp.
    stamp = time.gmtime(opts.build_timestamp)
    code = (opts.build_timestamp - 1767225600) // 60
    run(TOOLS/"aapt.exe", "package", "-f", "-M", manifest, "-S", ROOT/"res", "-I", PLATFORM, "-F", raw,
        "--version-code", str(code), "--version-name", time.strftime("%Y.%m.%d-%H%M", stamp))
    with zipfile.ZipFile(raw, "a", compression=zipfile.ZIP_DEFLATED) as apk, tarfile.open(runtime) as src:
        apk.write(OUT/"classes.dex", "classes.dex")
        apk.write(ROOT/"assets/pet.png", "assets/pet.png")
        apk.write(ROOT/"assets/pet-activities.png", "assets/pet-activities.png")
        apk.write(ROOT/"assets/pet-role-activities.png", "assets/pet-role-activities.png")
        for companion in sorted((ROOT/"assets/companions").glob("*.png")):
            apk.write(companion, "assets/companions/" + companion.name)
        apk.write(ROOT/"assets/java-json-canonicalization-LICENSE.txt", "assets/java-json-canonicalization-LICENSE.txt")
        if opts.device_checks:
            for name in ("tone.mp3", "tone.flac", "calibration.pdf"):
                apk.write(ROOT/"test"/"fixtures"/name, "assets/test/" + name)
        for item in src:
            name = Path(item.name).name
            if not item.isfile():
                continue
            if name == "LICENSE":
                apk.writestr("assets/llama-LICENSE", src.extractfile(item).read())
            if name in {"llama-completion", "llama-mtmd-cli"} or name.startswith("libggml") and name.endswith(".so") or name in {
                "libllama.so", "libllama-common.so", "libllama-completion-impl.so", "libmtmd.so"}:
                path = {"llama-completion": "libanswer.so", "llama-mtmd-cli": "libvision.so"}.get(name, name)
                apk.writestr("lib/arm64-v8a/" + path, src.extractfile(item).read())
    aligned = OUT / "aligned.apk"
    final = OUT / ("Aevora-checks.apk" if opts.device_checks else "Aevora-debug.apk")
    run(TOOLS/"zipalign.exe", "-f", "4", raw, aligned)
    run(TOOLS/"apksigner.bat", "sign", "--ks", HOME/".android/debug.keystore", "--ks-pass", "pass:android",
        "--out", final, aligned)
    run(TOOLS/"apksigner.bat", "verify", final)
    if opts.install:
        adb = SDK / "platform-tools/adb.exe"
        device = subprocess.check_output([adb,"shell","getprop","ro.product.model"],text=True).strip()
        if device != "24095PCADG":
            raise RuntimeError("Expected the authorised POCO X7")
        run(adb, "install", "--no-incremental", "-r", final)
        provision_cached_models(adb)
        run(adb,"shell","am","start","-W","-n",PACKAGE+"/.Chat")
    print(final)


if __name__ == "__main__":
    main()
