# Dictionary Client

An offline dictionary app for Android, built on [Aurelex](https://github.com/rg-software/aurelex) and the [goldendict-ng](https://github.com/xiaoyifang/goldendict-ng) engine. It reads your own dictionary files directly on the phone, with full Persian (right-to-left) support.

**[Download the latest release](https://github.com/mohsendict/dictionary-client/releases/latest)** (Android 9.0+, 64-bit ARM / arm64-v8a)

| Dark | Light |
| --- | --- |
| ![Dark theme](mockup.png) | ![Light theme](mockup_light.png) |

## Install

The app is not on Google Play. Download the APK from the release page, open it on your phone and allow installs from unknown sources when Android asks. Or over `adb`:

```bash
adb install DictionaryClient-0.0.13-arm64-v8a-release.apk
```

Every release is signed with the same key (certificate CN=Dictionary Client), so new versions install over old ones and keep your dictionaries and settings. Each release lists the APK's SHA-256.

## Features

- **Dictionary formats:** StarDict, DSL (Lingvo), MDict (.mdx/.mdd), Babylon (.bgl), XDXF, dictd, ZIM, Slob, Aard, SDict, GLS, EPWING, Lingvo .lsd, and Lingoes .ld2
- **Language pairs** across English, German, Italian, French and Persian, with Persian right-to-left layout
- **Hunspell** morphology, so inflected words (e.g. "worlds") find their headword
- **Pronunciation speaker:** plays the dictionary's own audio first, then falls back to the phone's text-to-speech in the right language
- **OCR camera lookup** (Tesseract), with an *OCR languages* page in Manage dictionaries to download or remove English, German, Italian, French and Persian language packs
- **Dictionary groups**, history, favorites, jump-to section list
- **Export favorites and history** (menu) to a CSV file you save anywhere: UTF-8, ready for Anki (word in the first column) or a spreadsheet; Persian and other scripts are kept intact
- **Storage choice:** keep dictionary indexes on internal storage or an SD card
- Dictionaries are never deleted by the app; removing one only switches it off
- Light and dark themes (in Settings)
- Interface in English (Japanese also available); Russian dictionaries work as before
- Android Auto Backup keeps only your history, favorites, groups and settings (not indexes or OCR packs)

## Building from source

See [README-BUILD.txt](README-BUILD.txt). In short: Qt 6.9.3 for Android, Android NDK, CMake and PowerShell, with the third-party libraries listed there built by the scripts in `build-scripts/`.

```bash
cd aurelex
AURELEX_VERSION_NAME=0.0.13 AURELEX_VERSION_CODE=13 \
  pwsh -NoProfile -File app/build.ps1 -Configuration Release
```

Release signing uses your own keystore through `AURELEX_KEYSTORE_PATH`, `AURELEX_KEYSTORE_PASSWORD`, `AURELEX_KEY_ALIAS` and `AURELEX_KEY_PASSWORD`. The project's release key is not in this repository.

## Repository layout

| Path | Contents |
| --- | --- |
| `aurelex/` | App and engine source with all Dictionary Client changes |
| `tools/` | lsd2dsl (Lingvo .lsd reader) and its shim |
| `build-scripts/` | Environment and dependency build scripts |
| `releases/` | Signed release APKs |
| `PROGRESS.md` | Development log and change history |

## Licence

GNU General Public License v3.0, as Aurelex and goldendict-ng. Third-party components and their licences are listed in [aurelex/NOTICES.md](aurelex/NOTICES.md).
