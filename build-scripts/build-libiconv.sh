#!/bin/bash
# 0.0.9: GNU libiconv (static) for the engine: bionic's iconv lacks the Windows
# codepages BGL needs (CP1252/1256/...). Installed into tools/deps/arm64-android.
set -e
W=/workspace/projects/97b14721-7a2d-47e6-b3e8-8970a248cc33/work
T=$W/tools; NDK=$T/ndk/android-ndk-r30; TB=$NDK/toolchains/llvm/prebuilt/linux-arm64/bin
API=28; P=$T/deps/arm64-android
cd $T/src; [ -f libiconv-1.17.tar.gz ] || curl -sLO https://ftp.gnu.org/pub/gnu/libiconv/libiconv-1.17.tar.gz
rm -rf /tmp/libiconv-1.17; tar xzf libiconv-1.17.tar.gz -C /tmp; cd /tmp/libiconv-1.17
export CC=$TB/aarch64-linux-android$API-clang AR=$TB/llvm-ar RANLIB=$TB/llvm-ranlib STRIP=$TB/llvm-strip
./configure --host=aarch64-linux-android --prefix=$P --enable-static --disable-shared --disable-nls CFLAGS="-O2 -fPIC" >/tmp/iconv-conf.log 2>&1
make -j2 >/tmp/iconv-make.log 2>&1
make install >/tmp/iconv-inst.log 2>&1
ls -la $P/lib/libiconv.a $P/lib/libcharset.a $P/include/iconv.h
echo ICONV_OK
