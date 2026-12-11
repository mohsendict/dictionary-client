#!/usr/bin/env bash
# Cross-compile all engine format deps for arm64-v8a / API 28 into $P.
# Resumable: each lib writes $P/.stamps/<name>. Usage: build-deps.sh [lib ...]
set -euo pipefail
W=/workspace/projects/97b14721-7a2d-47e6-b3e8-8970a248cc33/work
T=$W/tools
NDK=$T/ndk/android-ndk-r30
TB=$NDK/toolchains/llvm/prebuilt/linux-arm64/bin
API=28
P=$T/deps/arm64-android
SRC=$T/src
B=/tmp/dcbuild
mkdir -p $P/.stamps $SRC $B
export CC=$TB/aarch64-linux-android$API-clang CXX=$TB/aarch64-linux-android$API-clang++
export AR=$TB/llvm-ar RANLIB=$TB/llvm-ranlib STRIP=$TB/llvm-strip LD=$TB/ld.lld NM=$TB/llvm-nm
export CFLAGS="-O2 -fPIC" CXXFLAGS="-O2 -fPIC"
export PKG_CONFIG_LIBDIR=$P/lib/pkgconfig PKG_CONFIG_PATH=
J=2

CMK=(-G Ninja -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake -DANDROID_ABI=arm64-v8a
     -DANDROID_PLATFORM=$API -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF
     -DCMAKE_INSTALL_PREFIX=$P -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_PREFIX_PATH=$P
     -DCMAKE_FIND_ROOT_PATH=$P -DCMAKE_POLICY_VERSION_MINIMUM=3.5)

fetch() { # url dirname
  local url=$1 d=$2 f=$SRC/$(basename $1)
  [ -f $f ] || curl -sSL -o $f "$url"
  rm -rf $B/$d; mkdir -p $B; tar xf $f -C $B
}
done_() { touch $P/.stamps/$1; echo "=== $1 OK $(date -u +%T)"; }
have() { [ -f $P/.stamps/$1 ]; }

b_bzip2() {
  fetch https://sourceware.org/pub/bzip2/bzip2-1.0.8.tar.gz bzip2-1.0.8
  cd $B/bzip2-1.0.8
  for s in blocksort huffman crctable randtable compress decompress bzlib; do $CC $CFLAGS -c $s.c; done
  $AR rcs libbz2.a *.o; mkdir -p $P/lib $P/include; cp libbz2.a $P/lib; cp bzlib.h $P/include
}
b_xz() {
  fetch https://github.com/tukaani-project/xz/releases/download/v5.6.3/xz-5.6.3.tar.gz xz-5.6.3
  cmake -S $B/xz-5.6.3 -B $B/xz-b "${CMK[@]}" -DXZ_TOOL_XZ=OFF -DXZ_TOOL_XZDEC=OFF -DXZ_TOOL_LZMADEC=OFF -DXZ_TOOL_LZMAINFO=OFF -DXZ_TOOL_SCRIPTS=OFF -DXZ_DOC=OFF -DXZ_NLS=OFF -DBUILD_TESTING=OFF
  cmake --build $B/xz-b -j$J && cmake --install $B/xz-b
}
b_lzo() {
  fetch https://www.oberhumer.com/opensource/lzo/download/lzo-2.10.tar.gz lzo-2.10
  cmake -S $B/lzo-2.10 -B $B/lzo-b "${CMK[@]}" -DENABLE_STATIC=ON -DENABLE_SHARED=OFF
  cmake --build $B/lzo-b -j$J --target lzo_static_lib && cmake --install $B/lzo-b || true
  ls $P/lib/liblzo2.a
}
b_fmt() {
  [ -f $SRC/fmt-11.2.0.zip ] || curl -sSL -o $SRC/fmt-11.2.0.zip https://github.com/fmtlib/fmt/releases/download/11.2.0/fmt-11.2.0.zip
  rm -rf $B/fmt-11.2.0; (cd $B && unzip -q -o $SRC/fmt-11.2.0.zip)
  sed -i "41a #include <stdlib.h>" $B/fmt-11.2.0/include/fmt/format.h
  rm -rf $B/fmt-b
  cmake -S $B/fmt-11.2.0 -B $B/fmt-b "${CMK[@]}" -DFMT_TEST=OFF -DFMT_DOC=OFF
  cmake --build $B/fmt-b -j$J && cmake --install $B/fmt-b
}
b_zstd() {
  fetch https://github.com/facebook/zstd/releases/download/v1.5.6/zstd-1.5.6.tar.gz zstd-1.5.6
  cmake -S $B/zstd-1.5.6/build/cmake -B $B/zstd-b "${CMK[@]}" -DZSTD_BUILD_PROGRAMS=OFF -DZSTD_BUILD_SHARED=OFF -DZSTD_BUILD_TESTS=OFF
  cmake --build $B/zstd-b -j$J && cmake --install $B/zstd-b
}
b_ogg() {
  fetch https://downloads.xiph.org/releases/ogg/libogg-1.3.5.tar.gz libogg-1.3.5
  cmake -S $B/libogg-1.3.5 -B $B/ogg-b "${CMK[@]}" -DINSTALL_DOCS=OFF -DBUILD_TESTING=OFF
  cmake --build $B/ogg-b -j$J && cmake --install $B/ogg-b
}
b_vorbis() {
  fetch https://downloads.xiph.org/releases/vorbis/libvorbis-1.3.7.tar.gz libvorbis-1.3.7
  cmake -S $B/libvorbis-1.3.7 -B $B/vorbis-b "${CMK[@]}" -DOGG_ROOT=$P -DOgg_DIR=$P/lib/cmake/Ogg
  cmake --build $B/vorbis-b -j$J && cmake --install $B/vorbis-b
}
b_hunspell() {
  fetch https://github.com/hunspell/hunspell/releases/download/v1.7.2/hunspell-1.7.2.tar.gz hunspell-1.7.2
  cd $B/hunspell-1.7.2
  ./configure --host=aarch64-linux-android --prefix=$P --disable-shared --enable-static --without-ui --without-readline --disable-nls
  make -j$J -C src/hunspell && make -C src/hunspell install
  mkdir -p $P/lib/pkgconfig; cp hunspell.pc $P/lib/pkgconfig/ 2>/dev/null || true
}
b_eb() {
  local E=$W/aurelex/engine/thirdparty/eb
  cmake -S $E -B $B/eb-b "${CMK[@]}"
  cmake --build $B/eb-b -j$J
  mkdir -p $P/lib $P/include/eb
  $AR rcs $P/lib/libeb.a $(find $B/eb-b/CMakeFiles/eb.dir -name "*.o")
  cp $E/*.h $P/include/eb/
}
b_xapian() {
  bash $W/aurelex/scripts/build-xapian-android.sh $NDK arm64-v8a $P $B/xapian-work
}
b_icu() {
  fetch https://github.com/unicode-org/icu/releases/download/release-76-1/icu4c-76_1-src.tgz icu
  mv $B/icu $B/icu-src
  # host build (tools for data generation)
  mkdir -p $B/icu-host && cd $B/icu-host
  env -u CC -u CXX -u AR -u RANLIB -u STRIP -u LD -u NM CFLAGS=-O2 CXXFLAGS=-O2 \
    $B/icu-src/source/runConfigureICU Linux --disable-tests --disable-samples --disable-extras
  env -u CC -u CXX -u AR -u RANLIB -u STRIP -u LD -u NM make -j$J
  # cross build, static, data linked in as a static archive
  mkdir -p $B/icu-cross && cd $B/icu-cross
  $B/icu-src/source/configure --host=aarch64-linux-android --prefix=$P --with-cross-build=$B/icu-host \
    --enable-static --disable-shared --disable-tests --disable-samples --disable-extras --disable-tools \
    --with-data-packaging=static
  make -j$J && make install
}
b_zim() {
  fetch https://download.openzim.org/release/libzim/libzim-9.2.3.tar.xz libzim-9.2.3
  cat > $B/cross.txt <<EOF
[binaries]
c = '$CC'
cpp = '$CXX'
ar = '$AR'
strip = '$STRIP'
pkg-config = 'pkg-config'
[properties]
pkg_config_libdir = '$P/lib/pkgconfig'
[host_machine]
system = 'android'
cpu_family = 'aarch64'
cpu = 'aarch64'
endian = 'little'
EOF
  cd $B/libzim-9.2.3
  rm -rf build
  meson setup build --cross-file $B/cross.txt --prefix=$P --libdir=lib --default-library=static \
    -Dstatic-linkage=true -Dwith_xapian=false -Dexamples=false -Dtests=false -Ddoc=false
  ninja -C build -j$J && ninja -C build install
}

ALL="bzip2 xz lzo fmt zstd ogg vorbis hunspell eb xapian icu zim"
LIBS="${*:-$ALL}"
for l in $LIBS; do
  if have $l; then echo "--- $l already done"; continue; fi
  echo "=== building $l $(date -u +%T)"
  ( b_$l ) > $W/logs/dep-$l.log 2>&1 && done_ $l || { echo "!!! $l FAILED (see logs/dep-$l.log)"; tail -n 25 $W/logs/dep-$l.log; }
done
