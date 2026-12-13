# Novrin for Android

Dele's Android apps for the Novrin system (formerly Aevora), built for the Galaxy Tab S9 FE (SM-X510) and the POCO X7.

| Folder | App | Package |
|---|---|---|
| `launcher/` | **Novrin** – the home screen and system layer (My Home, Steam Toolkit, side sliders, standby, backup and app updates) | `org.aevora.home` |
| `echo/` | **ECHO** – the on-device AI assistant and avatar (`echo/android`) | `org.aevora.pocket` |

## Building

The launcher builds on GitHub Actions (`.github/workflows/launcher.yml`) on every push to `main`, and the APK is attached to the run as an artifact.
Release builds are signed with the release key, kept only in the repository secrets:

- `AEVORA_KEYSTORE_B64` – the keystore file, base64 encoded
- `AEVORA_KEYSTORE_PASSWORD` – the keystore password
- `AEVORA_KEY_PASSWORD` – the key password (if different)

Without them the build is debug-signed.

ECHO's build script (`echo/android/build.py`) was written for the old Windows laptop; a Linux/CI build is still to come.

## History

- Launcher source recovered from the working copy after the Windows laptop was formatted (Dec 2026).
- ECHO source from the private `aevora` repository, branch `codex/echo-routine-fix` (5 Dec 2026), folder `Mobile/AI Model`.

## Name
The system was renamed from Aevora to **Novrin** on 13 Dec 2026 (Novrin OS, by BJTM Technologies). Everything you see now says Novrin. The Android package names (`org.aevora.home`, `org.aevora.pocket`), the repository name and the secret names still say aevora on purpose: changing a package name makes Android treat it as a different app, so it would need another uninstall and would break updates.
