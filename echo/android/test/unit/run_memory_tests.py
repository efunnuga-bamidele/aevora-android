"""Compile and run the PC unit tests for the Android-free memory logic. Exit code 1 on failure."""
import os
from pathlib import Path
import shutil
import subprocess
import sys

ANDROID = Path(__file__).resolve().parents[2]
MEMORY = ANDROID / "src/org/aevora/pocket/memory"
OUT = ANDROID / "build/unit-memory"
JAVA = Path(os.environ.get("JAVA_HOME", Path.home() / "java/17.0.13+11")) / "bin"
# Classes free of Android imports; the SQLite store, Keystore, document and bundle classes are
# covered on device by test/MemoryDeviceChecks.java instead.
PURE = [
    "AesGcmCipherer", "BundleMerge", "Cipherer", "ConsolidationReport", "Embedder", "EntityRef",
    "ForgetReport", "MemoryContext", "MemoryDraft", "MemoryHit", "MemoryItem", "MemoryKind", "MemoryOrigin", "MemoryQuery",
    "MergeReport", "PassageSplitter", "PorterStemmer", "PrivacyLabel", "Ranking", "Relation", "Similarity",
    "SourceKind", "SourceRef", "TokenHasher", "Tokeniser", "Ulid", "Values",
]


def main():
    shutil.rmtree(OUT, ignore_errors=True)
    OUT.mkdir(parents=True)
    sources = [MEMORY / (name + ".java") for name in PURE] + [Path(__file__).with_name("MemoryTests.java")]
    for source in sources:
        if "import android." in source.read_text(encoding="utf-8"):
            sys.exit(f"{source.name} imports Android and cannot run on the PC")
    compiled = subprocess.run([str(JAVA / "javac"), "-encoding", "UTF-8", "--release", "8", "-Xlint:-options",
                               "-d", str(OUT), *map(str, sources)])
    if compiled.returncode != 0:
        sys.exit("Compilation failed")
    sys.exit(subprocess.run([str(JAVA / "java"), "-cp", str(OUT), "MemoryTests"]).returncode)


if __name__ == "__main__":
    main()
