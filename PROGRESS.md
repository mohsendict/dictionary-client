# Dictionary Client build — progress log
Host is **aarch64** Debian 13 (not x86_64!). Google NDK/JDK x86 binaries don't run.
- NDK: HomuHomu833/android-ndk-custom r30 aarch64-linux-gnu -> tools/ndk/
- JDK17 aarch64 (adoptium) -> tools/jdk17
- aapt2/zipalign etc native aarch64: lzhiyong/android-sdk-tools 37.0.0 static -> tools/sdktools-arm64 (use android.aapt2FromMavenOverride)
- Qt 6.9.3: android_arm64_v8a kit + need linux_arm64 desktop host kit (gcc_64 x86 one is useless)
- Deps prefix: tools/deps/arm64-android (vcpkg-like layout: include/, lib/) built by logs/build-deps.sh

## 2026-12-07 ~08:45 UTC status
- Toolchain ready: NDK r30 aarch64 (tools/ndk), JDK17 arm64, Qt 6.9.3 android_arm64_v8a + gcc_arm64 host, SDK platforms 35/36, build-tools 35.0.0 & 36.0.0 (copies of r35 with arm64 aapt2/zipalign from lzhiyong), pwsh 7.4.6 (tools/pwsh), gradle 8.9.
- tools/vcpkg/installed/arm64-android -> tools/deps/arm64-android (symlink, so VCPKG_BASE=tools/vcpkg).
- Deps done: bzip2 xz lzo zstd ogg vorbis hunspell eb(static .a hand-archived) xapian. fmt -> 11.2.0 (11.1.4 broke on libc++). ICU+libzim pending.
- Source edits: carve/CMakeLists (all readers + libs + MAKE_ZIM_SUPPORT/EPWING_SUPPORT), carve/gd_boundary.cc (filters+loaders, sound dirs, hunspell),
  Java importer (isOtherFormatName, EPWING trees, audio), StagingRules.hpp primaries, rename strings/manifest (applicationId via build.ps1 patch; Java namespace unchanged),
  speaker button (main.qml speakBtn; EngineController firstAudioUrl/speakText; AurelexActivity.speakText TTS),
  Settings dialog (theme radio, storage, about), StorageLocation.java (symlink relocation applied at startup from main.cpp).
- Build: source logs/env.sh; bash logs/build-native.sh (cmake+ninja chunks), then pwsh app/build.ps1 -Configuration Debug -SkipConfigure.
- 08:40 qmlcachegen wrapped (QSaveFile fails on workspace FS; writes via /tmp)
- 08:41 build-qtquick moved to /tmp/dc-build-qtquick (symlink): JuiceFS breaks QSaveFile (O_TMPFILE/linkat) used by qmltyperegistrar/qmlcachegen/androiddeployqt. /tmp is not persistent: recreate with 'build-native.sh reconf' if lost.
- 08:43 native libaurelex_arm64-v8a.so LINKS (all format readers + deps). Next: APK packaging
- 08:47 APK BUILT: dist/DictionaryClient-0.0.1-arm64-v8a-debug.apk (pkg com.mohsen.dictionaryclient, minSdk 28, arm64, v2 debug-signed; libaurelex has no >API28 libc imports). Next: host smoke via apt deps (task-13)

## 08:55 host smoke results (aurelex_smoke + /tmp/audiochk, samples via samples/make-samples.py, /tmp/dc-samples)
- Canonical regression (StarDict+DSL combined; MDX-only): both rc=0, no FAIL.
- Article text verified: SDict, Aard, GLS, XDXF, dictd, ZIM, Slob (generated), BGL (real file hist-geog-en-fr.bgl from readest fixtures, lookup "Histogram").
- Hunspell en_US + XDXF: "worlds" -> "world" article (morphology OK).
- Audio decoded to RIFF WAV via gd_get_audio: LSA (generated Vorbis), zipsounds .zips, sound directory.
- EPWING: compiled + enabled, NOT sample-tested (no free tiny fixture).
- Lingvo .lsd/.lud: not a goldendict-ng format (no reader in engine) -> removed from picker lists (Java + RemoteCatalog, count 43).
- Rebuild native+APK: task-16 (logs/native-rebuild2.log, logs/apk-2.log).
## 08:54 final APK rebuilt (lsd/lud dropped, NOTICES updated): dist/DictionaryClient-0.0.1-arm64-v8a-debug.apk sha256 70522429506f98e4ed95f5427fefb3053a7bfd2d46bc9c8ca6c5dc5cfeb43649, 69.6 MB, badging/signature verified. Delivered to user.

## 0.0.2 (09:25-) multilingual + release
- patch 0008: Folding::apply also drops Cf (ZWNJ/ZWJ/LRM/RLM) + tatweel, unifies ي/ى/ے->ی, ك->ک, ۀ/ە/ہ->ه, ٱ->ا; btreeidx antialias uses full fold when ignoreDiacritics.
- boundary: ignoreDiacritics=true; Persian ezafe fallback (retry without trailing ی on miss); hunspell dicts report language from file name (fa_IR.aff -> Persian).
- app: index wipe once (index-fold-version stamp "dc-fold-2"); bundled hunspell en_US/de_DE(frami)/it_IT/fr_FR(classical)/fa_IR (custom affix file) in android/assets/morphology, copied to staged/morphology on first run (stamp morphology-installed-v1); "Groups by language pair" button (createLanguagePairGroups, adds source-language morphology); TTS speaks in gdlangfrom language, dialog + voice settings when voice missing (no wrong-voice fallback); article CSS unicode-bidi:plaintext + Persian fonts; suggestion/history overlay dir=auto/text-align:start; QT_NO_DEBUG_OUTPUT; versionCode 2 / 0.0.2.
- Host tests (/tmp/mlq): fur/strasse/cafe/perche/naive, Persian ZWNJ/space/Arabic kaf+yeh/harakat/ezafe all resolve. Hunspell: Hauses, chevaux, allons, parlavo, parlano, houses, کتابها, کتاب‌هایم, خانه‌ام, بزرگترین resolve; irregular Häuser/gegangen/ging/libri/running/ran don't (not in hunspell affix data).
- Release keystore: keys/dictionaryclient-release.jks + keys/release-env.sh.
- 09:41 built dist/DictionaryClient-0.0.2-arm64-v8a-release.apk (release key CN=Dictionary Client, v2 sig, 65.1 MB). Not device-tested.
- 2026-12-07 19:41 UTC OCR deps: Leptonica 1.85.0 (zlib only, no codecs) + Tesseract 5.5.5 (LSTM-only, no OpenMP/legacy/graphics/archive/curl/tiff) built static for arm64-v8a API 28 c++_shared into tools/deps/arm64-android (lib/libleptonica.a 17 MB, lib/libtesseract.a 68 MB incl. -g debug info; stripped link ~4 MB). Script logs/build-ocr-deps.sh; link test tools/src-ocr/testlink/ocrtest links OK (Init/SetImage/GetUTF8Text). SDOT only in runtime-guarded PartialMatrixDotVector8DotProd (HWCAP_ASIMDDP); ARMv8.0 uses plain NEON. Not device-tested.

## 0.0.6 (19:29-19:58 UTC)
- UI: top row (search box with clear, pair button, dictionaries, menu), 5 round bottom buttons (prev/next dict, speaker accent, TOC, find), no tab bar; menu (re-scan, manage, groups, find, copy, night mode, clipboard, favorites add/open, OCR camera/photo, clear history, preferences); pair picker (recent + From/To EN/DE/IT/FA/FR -> "<From> → <To>" auto groups); accent #6EBEF0/#1E7DCD, headers #22303C/#DEECFA; article CSS compact. Host QML preview harness in /tmp/qprev (lost on reset).
- In-place dictionaries: data/dict-folders.txt (Java registers picked folder if readable; else staging fallback); excluded-dicts.txt; never deletes user files; gd_set_excluded + gd_scan_progress in boundary; headword-only (autoIndexMissing no-op).
- App data folder: files/data (migrated from files/ on first run); StorageLocation MOVED={"data"}; shared_prefs path via sharedPrefsDir().
- OCR: Tesseract 5.5.5 + Leptonica 1.85.0 static (logs/build-ocr-deps.sh), OcrJni.cpp, OcrActivity (CameraX 1.3.4 + gallery), tessdata_fast on demand. Bionic API28 run of test binary: "Das Haus ist groß." / Persian "کتاب خانه بزرگ" recognized.
- Size: OpenSSL + TLS/network-info plugins dropped, compressed native libs (extractNativeLibs=true), junk icons removed -> APK 31.1 MB.
- Not done: Xapian/FTS code still linked (UI removed, no FTS indexes built).

## 0.0.9 (2026-12-08 18:37-19:xx UTC)
- Native build OK (BUILD_RC=0) with GNU libiconv 1.17 static: libaurelex has cp1256 tables + aliases_lookup, no undefined iconv imports (bionic iconv no longer used).
- lsd2dsl compiled into libaurelex (lingvo::LSDOverlayReader, dc_lsd_to_dsl present).
- QDirIterator name filters are case-insensitive by default (no QDir::CaseSensitive) -> .BGL found; dispatch already CaseInsensitive; StagingRules/Java lowercase.
- Never-delete: removeStagedDir now refuses any dir holding a file; deleteIdentityFiles/deleteDictionaryFiles exclude only; removeSourceFileSet unused.
- Manager bar: 7 buttons fillWidth (pref 56x52, min 40 dp, icon 26 px), spacing 0.
- Menu: closes IME on open, bottomMargin above dock+keyboard, scrolls.
- Monochrome CSS in dcThemeCss.
- Bottom gap: imeOcclusion = surfaceBottom - visibleFrameBottom - bottomInset; with logged Nokia values 2034-2034-0 = 0.
- NOTICES.md + LICENSE-lsd2dsl.txt copied into app/android/assets.
0df10b125988208da2b387a3ba8dfeeeb610371f4c2e7ce467c7023e1c52d660  dist/DictionaryClient-0.0.9-arm64-v8a-release.apk
- 0.0.9 DELIVERED 2026-12-08 18:52 UTC: dist/DictionaryClient-0.0.9-arm64-v8a-release.apk, 30,992,127 bytes, versionCode 9, CN=Dictionary Client, lintRelease NewApi only in *Api30 helpers. No host QML preview this round (/tmp/qprev gone). BGL verified at iconv level only (not full engine lookup on host).
- 2026-12-08 20:06 UTC 0.0.9 REBUILT (same versionCode 9) with Jump-to fix: toc popup parked the WebView (was drawn under native WebView = invisible modal), titles from .gddicttitle, shared __dcNav scroll (getBoundingClientRect vs real scroller, minus fixed top bars) for Jump-to and prev/next. Host Chromium test /tmp/toct/t.py: 4 dicts listed with real titles, every header lands at top 0 (48 under a 48px fixed bar), inner-scroller case OK.
- 2026-12-08 20:13 UTC 0.0.9 rebuilt again: Jump-to list shows titles only (no numbers, no heading).

## 0.0.10 (2026-12-08 20:14 UTC)
- versionCode 10 / 0.0.10, same keystore (CN=Dictionary Client). Jump to: titles only, tap closes list + scrolls header to top (popup parks native WebView); prev/next use same __dcNav scroll math. lintRelease: NewApi only in *Api30 helpers. d85a099cbe2d592824dfe440f8ebe35461891e4559b026aff7723bc8ab73c8fa  dist/DictionaryClient-0.0.10-arm64-v8a-release.apk, 30,997,403 bytes.
- dist/DictionaryClient-0.0.9-arm64-v8a-release.apk restored to the 18:52 delivery (sha256 0df10b12…d660); intermediate 0.0.9 rebuilds (20:06, 20:12) superseded by 0.0.10.

## 0.0.11 — DELIVERED 2026-12-09 ~14:53 UTC
dist/DictionaryClient-0.0.11-arm64-v8a-release.apk, 31,281,688 bytes, versionCode 11, sha256 e7d500df6638f62e87e40b02a12a20cfc4357dda7c3063ff0d9f1e836e319e11, CN=Dictionary Client.
- Android 15/16 insets: API30+ typed insets (InsetsApi30: systemBars|displayCutout, ime) replace stale getWindowVisibleDisplayFrame; window paddings 0. API 28-29 path unchanged. Not device-verified.
- Recreate/"closes": configChanges + colorMode|touchscreen|fontWeightAdjustment|grammaticalGender; enableOnBackInvokedCallback=false; onDestroy logs finishing/changingConfig (kill still needed: Qt can't restart in-process). Friend logcat showed recreate+relaunch within ~1 s at 12:45:15 and 12:46:54.
- SD card: own DictionaryClient/data tree excluded from scan; "No supported dictionaries were found in …" banner.
- Lingoes .ld2 (dc_ld2.cpp, GPLv3 port of kdictionary-lingoes, NOTICES + licence in assets). Full-engine host test (/tmp/hostsmoke aurelex_smoke) lookups OK: EJDIC EN-JA (apple), French&English-Persian (knowledge), Generic EN-FA (house), MHM FA-EN (کتاب). ?LDX header untested.
- 16 KB: CameraX 1.3.4 -> 1.4.2 (libimage_processing_util_jni was 4 KB aligned). All 51 .so LOAD align >= 16 KB; zipalign -c -P 16 OK.
- lintRelease: NewApi only in ImeAnimApi30/InsetsApi30/StorageApi30.

## 0.0.12 (DELIVERED 2026-12-09 ~15:20 UTC)
- dist/DictionaryClient-0.0.12-arm64-v8a-release.apk, 31,313,420 bytes, versionCode 12, sha256 287ec89fd51503a28602caa7a28fb47b815f877d80ef2b550240f808dce5fc9f. Release keystore (CN=Dictionary Client), zipalign -P 16 OK, 51 .so all LOAD align >=16 KB, lintRelease NewApi only in ImeAnimApi30/InsetsApi30/StorageApi30.
- Popups: generic _popTrack/_anyPopup; every Popup/Dialog/Menu (tocPopup, freeSpaceDialog, create/rename/deleteGroupDialog, groupPicker, mainMenu, clearHistoryConfirm, pairPicker, settingsDialog, moveConfirm) parks the native WebView (_articleParked) while open, restores when the last closes.
- Edge-to-edge (SDK>=35): OcrActivity top/bottom bars padded by system bars + cutout (preview stays full-bleed); LauncherActivity/CrashLogActivity root padded. API 28-34 unchanged.
- OCR languages page (Manage dictionaries > "OCR languages"): eng/deu/ita/fra/fas, installed state, size, download with progress + cancel, remove, offline/failed messages. Downloads run in Java (OcrPacks.java, Android HTTPS; the Qt build has no TLS backend), polled by EngineController every 300 ms. On-demand download in OcrActivity unchanged.
- Build note: first attempt failed (QNetworkReply incomplete type in header); QNetworkAccessManager path replaced by OcrPacks. NOTE: RemoteCatalog uses QNAM https and the APK has no Qt TLS plugin; catalog fetch may fail on device (unverified, pre-existing).
- Not device-verified: popups on Android 10, OCR insets on Android 16, OCR pack download/remove.

## 0.0.13 (2026-12-26 07:51 – 08:20 UTC) — BUILT 2026-12-26 08:05 UTC
dist/DictionaryClient-0.0.13-arm64-v8a-release.apk, 31,324,676 bytes, versionCode 13 / 0.0.13, sha256 33e553156a49ab6361918f5c72d873d90492e04ca295ce3c6bee7f712e298e7d. Release keystore, CN=Dictionary Client (cert SHA-256 fab8c44d…0794, same as 0.0.12). zipalign -c -P 16 OK; 51 .so, all LOAD align >= 16 KB; lintRelease NewApi only in ImeAnimApi30/InsetsApi30/StorageApi30 (logs/lint-0.0.13.txt; new UnusedAttribute = dataExtractionRules on minSdk 28, ignored there by design).
- Build note: /tmp/dc-build-qtquick was gone (sandbox reset) -> logs/build-native.sh reconfigured from scratch; logs/release-0.0.13.sh.
- ArticleServer: random 128-bit per-launch token (QRandomGenerator::system, 32 hex) is the first path segment; baseUrl() = http://127.0.0.1:<port>/<token>, so the single rewrite point (EngineController::rewriteArticleUrls: bres://, gdau://, qrc:///, gdlookup) and every QML user of articleBaseUrl carry it. No/wrong token -> 403. /bres/ + /gdau/: repeated percent-decoding (catches %252e), '\' treated as '/', any whole '..' segment, empty dictId, drive-letter or UNC file part -> 403 ('a..mp3' and MDX's single leading '/' still allowed). ACAO:* kept (Dark Reader stylesheet fetch), misleading "localhost exposes nothing" comment replaced.
- Engine (patches/0011-resource-path-containment.patch): Utils::Fs::isInsideAnyRoot (canonical paths both sides). DSL: disk hit must be inside containing folder / resourceDir1 / resourceDir2 else falls through to zip/.lsa. XDXF + GLS: folder attempt must stay in folder, .files attempt in <dict>.files (or folder); zip untouched.
- OcrPacks: tessdata_fast pinned to commit 87416418657359cb625c412a48b6e1d6d41c29bd; size + SHA-256 for eng 4113088/7d4322bd…, deu 1525436/19d219bb…, ita 2701314/b8f89e1e…, fra 1130365/ced03756…, fas 431500/db1c0a91… (git blob ids cross-checked with GitHub tree API). Verified before renaming .part; .part deleted on any failure. OcrActivity on-demand download now calls OcrPacks.download (one code path).
- Online catalog: CatalogFetch.java (HttpsURLConnection, https-only redirects, If-Modified-Since, 4 MiB cap) started from EngineController::fetchCatalog, polled every 250 ms; result handling shared in finishCatalogFetch (304/err/too-large/parse). Host build keeps QNAM path.
- Backup: android:fullBackupContent=@xml/backup_rules + android:dataExtractionRules=@xml/data_extraction_rules; include only files/data/{history,favorites,groups,settings}.json, data/ui.ini, sharedpref ocr.xml.
- New: menu "Export favorites and history" -> CSV (UTF-8 BOM, Anki #separator/#html/#columns header, word,type,language pair,timestamp ISO-8601 UTC) via SAF ACTION_CREATE_DOCUMENT + toast. New favorites/history entries now store "ts"; older entries export with empty timestamp.
- OCR Persian line-drop fix: textord_noise_rejrows=0 when fas is loaded (tesseract-ocr/tesseract#4582).
- Russian UI translation removed (aurelex.ru.ts/.qm, values-ru, CMake qrc entry, resConfigs now "en","ja", update-translations default). Engine Cyrillic handling, Russian dictionaries, sample dicts untouched. Japanese kept.
- Tests: app/tests article_server_test PASS (18 checks incl. ../, %2e%2e%2f, ..%5c, %252e, missing/wrong token, nested + 'a..mp3' + Persian names served). Host aurelex_smoke (apt deps): CI fixture set (StarDict+DSL.dz+nested DSL) all OK except FTS_BODY/FTS_WILD (FTS stubbed since 0.0.6, expected); MDX OK; XDXF/GLS/SDict/Aard lookups OK; DSL/XDXF/GLS resources: legit + nested served, '../secret.png' refused; symlinked DSL folder serves resources. catalog_test (7) + staged_cleanup_test (3) failures are pre-existing (Dictionary Client's extra formats vs upstream expectations; files untouched this round).
- Not device-verified: token URLs in WebView (images/CSS/audio/dark mode), catalog over Java HTTPS, OCR pack verification on device, SAF export, Auto Backup.
- 2026-12-26 08:40 UTC: 0.0.13 source zip created: /workspace/work/DictionaryClient-0.0.13-source.zip, 22,712,274 bytes, sha256 bf9c603e0d282cf32ebdf2b3e5a5501af78bb469913c32fba4e9b4ac3b6b0622 (no keystore, no releases/). Raw APK link https://github.com/mohsendict/dictionary-client/raw/main/releases/DictionaryClient-0.0.13-arm64-v8a-release.apk verified HTTP 200.
