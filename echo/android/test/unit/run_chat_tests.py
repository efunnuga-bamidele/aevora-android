"""Compile and run the PC unit tests for the Android-free chat streaming and voice avatar rules. Exit code 1 on failure."""
import os
from pathlib import Path
import shutil
import subprocess
import sys

ANDROID = Path(__file__).resolve().parents[2]
POCKET = ANDROID / "src/org/aevora/pocket"
OUT = ANDROID / "build/unit-chat"
JAVA = Path(os.environ.get("JAVA_HOME", Path.home() / "java/17.0.13+11")) / "bin"
PURE = ["ReplyStream", "FlowBreaks", "ReplyDetails", "UnreadableAttachment", "VoiceAvatar", "ActionCardText",
        "AttachmentText", "PetWalk", "ConversationDrafts", "LocalAnswerText"]
TESTS = ["ReplyStreamTests", "ReplyActionTests", "VoiceAvatarTests", "ActionCardTests", "AttachmentTextTests",
         "PetWalkTests", "ConversationDraftTests", "LocalAnswerTextTests"]


def main():
    shutil.rmtree(OUT, ignore_errors=True)
    OUT.mkdir(parents=True)
    sources = [POCKET / (name + ".java") for name in PURE] + [Path(__file__).with_name(name + ".java") for name in TESTS]
    for source in sources:
        if "import android." in source.read_text(encoding="utf-8"):
            sys.exit(f"{source.name} imports Android and cannot run on the PC")
    compiled = subprocess.run([str(JAVA / "javac"), "-encoding", "UTF-8", "--release", "8", "-Xlint:-options",
                               "-d", str(OUT), *map(str, sources)])
    if compiled.returncode != 0:
        sys.exit("Compilation failed")
    for name in TESTS:
        if subprocess.run([str(JAVA / "java"), "-cp", str(OUT), "org.aevora.pocket." + name]).returncode != 0:
            sys.exit(1)


if __name__ == "__main__":
    main()
