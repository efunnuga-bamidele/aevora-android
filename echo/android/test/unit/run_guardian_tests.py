"""Compile and run the PC unit tests for the Android-free Guardian rules engine. Exit code 1 on failure."""
import os
from pathlib import Path
import shutil
import subprocess
import sys

ANDROID = Path(__file__).resolve().parents[1].parent
GUARDIAN = ANDROID / "src/org/aevora/pocket/guardian"
sys.path.insert(0, str(ANDROID))
from build import canonical_json_jar

TESTS = Path(__file__).resolve().parent / "guardian"
OUT = ANDROID / "build/unit-guardian"
JAVA = Path(os.environ.get("JAVA_HOME", Path.home() / "java/17.0.13+11")) / "bin"


def main():
    shutil.rmtree(OUT, ignore_errors=True)
    OUT.mkdir(parents=True)
    jar = canonical_json_jar()
    android_sources = {
        "ActionGrantKeys.java", "CalendarAgendaAccess.java", "CloudSettings.java", "GuardianActivity.java", "GuardianSettings.java",
        "MemoryGateway.java", "NotificationDigest.java", "PhonePrivacy.java",
    }
    sources = sorted(path for path in GUARDIAN.glob("*.java") if path.name not in android_sources)
    sources.extend(sorted(TESTS.glob("*.java")))
    sources.extend(sorted((GUARDIAN.parent / "tools").glob("*.java")))
    sources.extend(GUARDIAN.parent / filename for filename in (
        "RoutineTime.java", "RoutineReminderRequest.java", "ChatModel.java", "DownloadAsset.java", "MediaProjector.java",
    ))
    for source in sources:
        if "import android." in source.read_text(encoding="utf-8"):
            sys.exit(f"{source.name} imports Android and cannot run on the PC")
    compiled = subprocess.run([str(JAVA / "javac"), "-encoding", "UTF-8", "--release", "8", "-Xlint:-options",
                               "-cp", str(jar), "-d", str(OUT), *map(str, sources)])
    if compiled.returncode != 0:
        sys.exit("Compilation failed")
    sys.exit(subprocess.run([str(JAVA / "java"), "-cp", os.pathsep.join(map(str, (OUT, jar))), "org.aevora.pocket.guardian.GuardianRulesTests"]).returncode)


if __name__ == "__main__":
    main()
