#!/usr/bin/env bash
# Cross-compile Leptonica + Tesseract (static, LSTM-only) for arm64-v8a / API 28 into $P.
# Resumable: each lib writes $P/.stamps/<name>. Usage: build-ocr-deps.sh [leptonica tesseract testlink]
# Long builds: run in background, e.g.  nohup bash logs/build-ocr-deps.sh > logs/ocr-build.out 2>&1 &
set -euo pipefail
W=/workspace/projects/97b14721-7a2d-47e6-b3e8-8970a248cc33/work
source $W/logs/env.sh
T=$W/tools
NDK=$T/ndk/android-ndk-r30
TB=$NDK/toolchains/llvm/prebuilt/linux-arm64/bin
API=28
P=$T/deps/arm64-android
S=$T/src-ocr          # sources + build dirs (persistent, not /tmp)
LEPT_VER=1.85.0
TESS_VER=5.5.5
J=2
mkdir -p $P/.stamps $S

# Same conventions as build-deps.sh. ANDROID_STL=c++_shared to match the app.
# No -march: NDK default for arm64-v8a is plain armv8-a (no dotprod/fp16/i8mm/SVE).
CMK=(-G Ninja -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake
     -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-$API -DANDROID_STL=c++_shared
     -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF
     -DCMAKE_INSTALL_PREFIX=$P -DCMAKE_INSTALL_LIBDIR=lib -DCMAKE_POSITION_INDEPENDENT_CODE=ON
     -DCMAKE_PREFIX_PATH=$P -DCMAKE_FIND_ROOT_PATH=$P -DCMAKE_POLICY_VERSION_MINIMUM=3.5
     -DCMAKE_C_FLAGS=-fPIC -DCMAKE_CXX_FLAGS=-fPIC)

fetch() { # url file dir
  [ -f $S/$2 ] || curl -sSL -o $S/$2 "$1"
  [ -d $S/$3 ] || tar xf $S/$2 -C $S
}
done_() { touch $P/.stamps/$1; echo "=== $1 OK $(date -u +%T)"; }
have() { [ -f $P/.stamps/$1 ]; }

b_leptonica() {
  fetch https://github.com/DanBloomberg/leptonica/releases/download/$LEPT_VER/leptonica-$LEPT_VER.tar.gz \
        leptonica-$LEPT_VER.tar.gz leptonica-$LEPT_VER
  # Minimal: only zlib (NDK sysroot libz). No image codecs: pixels come from Android Bitmaps.
  cmake -S $S/leptonica-$LEPT_VER -B $S/build-leptonica "${CMK[@]}" \
    -DSW_BUILD=OFF -DBUILD_PROG=OFF -DSTRICT_CONF=OFF \
    -DENABLE_ZLIB=ON -DENABLE_PNG=OFF -DENABLE_GIF=OFF -DENABLE_JPEG=OFF \
    -DENABLE_TIFF=OFF -DENABLE_WEBP=OFF -DENABLE_OPENJPEG=OFF
  cmake --build $S/build-leptonica -j$J
  cmake --install $S/build-leptonica
}

b_tesseract() {
  fetch https://github.com/tesseract-ocr/tesseract/archive/refs/tags/$TESS_VER.tar.gz \
        tesseract-$TESS_VER.tar.gz tesseract-$TESS_VER
  # Patches (idempotent):
  #  1) tesseract's if(ANDROID) block requires cpu_features' CpuFeaturesNdkCompat, which is only
  #     used by simddetect.cpp on 32-bit ARM (HAVE_NEON && !__aarch64__) -> skip it on aarch64.
  #  2) if(ANDROID_TOOLCHAIN) adds -D__ANDROID_API_FUTURE__ (exposes post-API-28 declarations)
  #     -> disabled so headers stay at minSdk 28.
  local TS=$S/tesseract-$TESS_VER
  sed -i 's/^if(ANDROID)$/if(ANDROID AND NOT CMAKE_SYSTEM_PROCESSOR MATCHES "aarch64")/' $TS/CMakeLists.txt
  sed -i 's/^if(ANDROID_TOOLCHAIN)$/if(FALSE) # patched: was ANDROID_TOOLCHAIN/' $TS/CMakeLists.txt
  # On aarch64 the CMake script sets HAVE_NEON=TRUE (plain NEON, always present on ARMv8).
  # The SDOT kernel (intsimdmatrixneon.cpp) is compiled with __attribute__((target("+dotprod")))
  # only and is selected at runtime via getauxval(AT_HWCAP) & HWCAP_ASIMDDP (simddetect.cpp),
  # so ARMv8.0 CPUs (Snapdragon 660) use the plain NEON path. ENABLE_NATIVE stays OFF.
  cmake -S $S/tesseract-$TESS_VER -B $S/build-tesseract "${CMK[@]}" \
    -DLeptonica_DIR=$P/lib/cmake/leptonica \
    -DSW_BUILD=OFF -DOPENMP_BUILD=OFF -DBUILD_TRAINING_TOOLS=OFF -DBUILD_TESTS=OFF \
    -DGRAPHICS_DISABLED=ON -DDISABLED_LEGACY_ENGINE=ON -DENABLE_LTO=OFF -DENABLE_NATIVE=OFF \
    -DFAST_FLOAT=ON -DDISABLE_ARCHIVE=ON -DDISABLE_CURL=ON -DDISABLE_TIFF=ON \
    -DENABLE_CCACHE=OFF -DINSTALL_CONFIGS=ON \
    -DLEPT_TIFF_RESULT=1 -DLEPT_TIFF_RESULT__TRYRUN_OUTPUT=
  cmake --build $S/build-tesseract -j$J   # also builds the tesseract CLI (install() expects it); not used
  cmake --install $S/build-tesseract
}

b_testlink() {
  # Compile+link-only check for an Android executable using the static libs.
  local D=$S/testlink; mkdir -p $D
  cat > $D/ocrtest.cpp <<'EOF'
#include <tesseract/baseapi.h>
#include <leptonica/allheaders.h>
#include <cstdio>
int main() {
  tesseract::TessBaseAPI api;
  if (api.Init("/data/local/tmp/tessdata", "eng", tesseract::OEM_LSTM_ONLY)) return 1;
  PIX *pix = pixCreate(64, 32, 8);
  api.SetImage(pix);
  char *txt = api.GetUTF8Text();
  std::printf("%s\n", txt ? txt : "");
  delete[] txt;
  api.End();
  pixDestroy(&pix);
  return 0;
}
EOF
  local LEPTLIB; LEPTLIB=$(ls $P/lib/libleptonica.a $P/lib/liblept*.a 2>/dev/null | head -1)
  # Link against c++_shared (NDK clang++ default; the app uses c++_shared):
  $TB/aarch64-linux-android$API-clang++ -O2 -fPIC -std=c++17 -I$P/include $D/ocrtest.cpp \
    -o $D/ocrtest $P/lib/libtesseract.a $LEPTLIB -lz -lm -llog
  $TB/llvm-readelf -d $D/ocrtest | grep NEEDED
  file $D/ocrtest || true
}

ALL="leptonica tesseract testlink"
LIBS="${*:-$ALL}"
for l in $LIBS; do
  if [ $l != testlink ] && have $l; then echo "--- $l already done"; continue; fi
  echo "=== building $l $(date -u +%T)"
  ( b_$l ) > $W/logs/dep-$l.log 2>&1 && { [ $l = testlink ] && echo "=== testlink OK" || done_ $l; } \
    || { echo "!!! $l FAILED (see logs/dep-$l.log)"; tail -n 25 $W/logs/dep-$l.log; exit 1; }
done
