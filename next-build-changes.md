# Dictionary Client 0.0.6 change list (agreed with Mohsen 2026-12-07 14:20 UTC, awaiting "go")
Mockups: /workspace/work/mock/mockup.png (dark, m.py), mockup_light.png (m_light.py), icons3.png (icon3.py)
1. Read dictionaries in place, no copy into app storage.
2. Headword-only indexing; remove full-text search + FTS tab.
3. Top: 4 rounded boxes: search (clear x), language-pair button, dictionaries button, menu.
4. Bottom: 5 circular buttons always visible on every screen: prev dict, next dict, speaker (accent-filled), dict list/TOC, find on page.
5. No full-width bars behind boxes/circles.
6. Remove bottom tab bar; menu: Re-scan, Manage dictionaries, Find on page, Copy text, Night mode, Look up clipboard, Favorites, Clear history, Preferences.
7. Word list fills screen while typing; history when empty.
8. Language-pair picker: recent pairs + From/To lists (EN/DE/IT/FA/FR).
9. Dictionary manager: format icon, name, pair, checkbox, drag reorder, re-scan.
10. Indexing progress screen per dict + notification.
11. Compact look.
12. Accent: dark #6EBEF0, light #1E7DCD; headers slate blue (dark #22303C, light #DEECFA).
13. Light/dark/system themes + Night mode toggle.
14. Icon: icon3 (bg #4A6A8C, shadow #38526E, cover #1E2834, pages #ECF0F4/#D6DCE4, lines/speaker #7A86B8).
15. Adaptive + round icon.
16. White silhouette for ic_notification + ic_tile_lookup.
Keep: all formats, Persian RTL, TTS rules, storage setting, release key, Android 9+ / Nokia API 29 compatibility.
17. Size trim (approved 14:24): drop OpenSSL + QtNetwork/online catalog, drop Xapian/FTS code, keep one Qt Controls style only, remove macicon.icns/splash junk, consider compressing native libs. Target ~45-50 MB.
18. OCR requested (14:24): proposed Tesseract (supports Persian; ML Kit lacks Arabic script), language packs downloaded on demand; awaiting his choice of camera vs photo flow.
18 (updated 14:27). OCR: both live camera (CameraX) and gallery photo; tap a word to look it up. Tesseract + Leptonica, tessdata_fast packs for eng/deu/ita/fra/fas downloaded on first use via Android's built-in HTTPS (no OpenSSL), or user can drop .traineddata files into the data folder manually.
19. One user-selectable "App data" folder (picker, like the dictionary folders) holding EVERYTHING the app writes: indexes, OCR language packs, cache, history/favorites, settings exports; migration when changed. Dictionary folders selected separately (one or more), read in place.
Size estimate after trim + OCR: ~50-55 MB (OCR libs + CameraX ~4-6 MB), packs a few MB each, stored in the data folder.
20. (added 19:29) Remove the "DC Crash Log" launcher icon from the home screen (leftover debug launcher activity in 0.0.5). Crash log may stay reachable from Settings/menu only, not as a launcher entry.
GO given by Mohsen 2026-12-07 19:29 UTC: build 0.0.6.

## Queued for 0.0.13 (Mohsen 2026-12-11: wait for more changes before building)
- Tesseract Persian line-drop fix (one config setting), held until more changes are collected.

## 0.0.13 GO (Mohsen 2026-12-26 07:49 UTC): "apply them"
- ArticleServer: reject '..' segments + absolute paths for bres/gdau; canonical path containment in DSL/XDXF/GLS loaders (allow dict folder, resource dirs, zip); random per-launch token as first URL segment; tests for ../, %2e%2e%2f, missing token. Keep Access-Control-Allow-Origin unless dark mode verified without it.
- OCR packs: pin tessdata_fast commit, verify size + SHA-256 before renaming .part.
- Online catalog: fetch via Java HTTPS (like OcrPacks), not Qt QNAM.
- Backup rules: fullBackupContent + dataExtractionRules, only history/favorites/groups/settings.
- New: Export favorites and history to CSV (Anki-friendly).
- Russian translation left as is (English UI only matters).
- Plus queued Tesseract Persian line-drop fix.
- Must not drop any dictionary format.
- 2026-12-26 07:51 UTC (Mohsen): remove the Russian UI translation entirely (UI English for Russian); Russian dictionaries / engine Cyrillic handling untouched; Japanese stays.
- DONE 2026-12-26 08:20 UTC: all items above built into 0.0.13 (see logs/PROGRESS.md).
