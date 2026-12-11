Dictionary Client 0.0.12 (versionCode 12) - source
Fork of Aurelex (GPLv3), goldendict-ng engine, Qt 6.9.3, Android arm64-v8a, minSdk 28, targetSdk 36.

aurelex/        app + engine source with all Dictionary Client changes
tools/          lsd2dsl (MIT) and its boost shim; Lingoes .ld2 reader is aurelex/third_party/ld2 (GPLv3)
build-scripts/  env.sh, build-deps.sh, build-libiconv.sh, build-ocr-deps.sh, build-native.sh, release scripts
PROGRESS.md     build log and change history

Third-party libraries are built from upstream releases: zlib 1.3.1, bzip2 1.0.8, xz 5.6.3, zstd 1.5.6, lzo 2.10,
libogg 1.3.5, libvorbis 1.3.7, hunspell 1.7.2, ICU 76.1, libzim 9.2.3, fmt 11.x, GNU libiconv 1.17,
Leptonica 1.85.0, Tesseract 5.5.5. CameraX 1.4.2.

Release signing: supply your own keystore via AURELEX_KEYSTORE_PATH / AURELEX_KEYSTORE_PASSWORD /
AURELEX_KEY_ALIAS / AURELEX_KEY_PASSWORD. The release keystore is NOT included.
Build: cd aurelex; pwsh -NoProfile -File app/build.ps1 -Configuration Release
       with AURELEX_VERSION_NAME=0.0.12 AURELEX_VERSION_CODE=12
