cmake_minimum_required(VERSION 3.18)
project(aurelex LANGUAGES C CXX)

# The all-Qt (Qt Quick/WebView) Android app that drives the carve IN-PROCESS
# (no :engine process, no JNI bridge).
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_AUTOMOC ON)
set(CMAKE_AUTORCC ON)

# The Qt android toolchain doesn't define __ANDROID_API__, but bionic's iconv.h/
# libc APIs guard on it (`#if __ANDROID_API__ >= 28`). iconv needs API 28+; define
# the full build platform (35) here so iconv and friends are declared.
add_compile_definitions(__ANDROID_API__=35)
# Dictionary Client release: compile out qDebug() chatter (engine + app).
# qInfo/qWarning stay, they feed the in-app diagnostics log.
add_compile_definitions(QT_NO_DEBUG_OUTPUT)

if(NOT QT_BASE)
    message(FATAL_ERROR "QT_BASE must be set (C:/Qt/6.9.3)")
endif()
if(NOT QT_HOST_PATH)
    message(FATAL_ERROR "QT_HOST_PATH must be set (host desktop kit)")
endif()
if(NOT VCPKG_BASE)
    message(FATAL_ERROR "VCPKG_BASE must be set (C:/vcpkg)")
endif()

if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(QT_ANDROID_ROOT "${QT_BASE}/android_arm64_v8a")
    set(VCPKG_TRIPLET "arm64-android")
elseif(ANDROID_ABI STREQUAL "x86_64")
    set(QT_ANDROID_ROOT "${QT_BASE}/android_x86_64")
    set(VCPKG_TRIPLET "x64-android")
else()
    message(FATAL_ERROR "the app builds for android ABIs only")
endif()

set(Qt6_DIR           "${QT_ANDROID_ROOT}/lib/cmake/Qt6"           CACHE PATH "" FORCE)
set(Qt6Core_DIR       "${QT_ANDROID_ROOT}/lib/cmake/Qt6Core"       CACHE PATH "" FORCE)
set(Qt6Gui_DIR        "${QT_ANDROID_ROOT}/lib/cmake/Qt6Gui"        CACHE PATH "" FORCE)
set(Qt6Xml_DIR        "${QT_ANDROID_ROOT}/lib/cmake/Qt6Xml"        CACHE PATH "" FORCE)
set(Qt6Concurrent_DIR "${QT_ANDROID_ROOT}/lib/cmake/Qt6Concurrent" CACHE PATH "" FORCE)
set(Qt6Qml_DIR        "${QT_ANDROID_ROOT}/lib/cmake/Qt6Qml"        CACHE PATH "" FORCE)
set(Qt6Quick_DIR      "${QT_ANDROID_ROOT}/lib/cmake/Qt6Quick"      CACHE PATH "" FORCE)
set(Qt6WebView_DIR    "${QT_ANDROID_ROOT}/lib/cmake/Qt6WebView"    CACHE PATH "" FORCE)
set(Qt6Network_DIR    "${QT_ANDROID_ROOT}/lib/cmake/Qt6Network"    CACHE PATH "" FORCE)
set(Qt6QuickControls2_DIR "${QT_ANDROID_ROOT}/lib/cmake/Qt6QuickControls2" CACHE PATH "" FORCE)
set(Qt6QuickControls2Impl_DIR "${QT_ANDROID_ROOT}/lib/cmake/Qt6QuickControls2Impl" CACHE PATH "" FORCE)
set(Qt6QuickControls2Material_DIR "${QT_ANDROID_ROOT}/lib/cmake/Qt6QuickControls2Material" CACHE PATH "" FORCE)
set(Qt6QuickControls2MaterialStyleImpl_DIR "${QT_ANDROID_ROOT}/lib/cmake/Qt6QuickControls2MaterialStyleImpl" CACHE PATH "" FORCE)

find_package(Qt6 REQUIRED COMPONENTS Core Gui Xml Concurrent Qml Quick QuickControls2 WebView Network)

set(VCPKG_ANDROID_ROOT "${VCPKG_BASE}/installed/${VCPKG_TRIPLET}")
link_directories("${VCPKG_ANDROID_ROOT}/lib")

# Reuse the carve object library (real Qt engine). Its CMake requires the same
# -D QT_BASE/QT_HOST_PATH/VCPKG_BASE and the android ABI it already handles.
set(CARVE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../carve")
add_subdirectory("${CARVE_DIR}" carve)

set(ENGINE_SRC "${CMAKE_CURRENT_SOURCE_DIR}/../engine")

qt_add_executable(aurelex
    main.cpp
    EngineController.cpp
    OcrJni.cpp
    RemoteCatalog.cpp
    ArticleServer.cpp
    $<TARGET_OBJECTS:aurelex_carve>
)

# Bundled resources. Declared with qt_add_resources rather than .qrc files +
# AUTORCC: AUTORCC does not emit the payload files listed *inside* a .qrc as
# dependencies of the generated qrc_*.cpp, so regenerating a bundled font (e.g.
# the icon subset) left the stale glyphs in the APK. qt_add_resources tracks
# every FILES entry, so changing a .ttf or .qm re-runs rcc.
qt_add_resources(aurelex "fonts"
    PREFIX "/fonts"
    BASE "${CMAKE_CURRENT_SOURCE_DIR}/res/fonts"
    FILES
        "${CMAKE_CURRENT_SOURCE_DIR}/res/fonts/MaterialIcons-Regular.ttf"
        "${CMAKE_CURRENT_SOURCE_DIR}/res/fonts/MaterialSymbols-Outlined-subset.ttf"
)
qt_add_resources(aurelex "i18n"
    PREFIX "/i18n"
    BASE "${CMAKE_CURRENT_SOURCE_DIR}/i18n"
    FILES
        "${CMAKE_CURRENT_SOURCE_DIR}/i18n/aurelex_ru.qm"
        "${CMAKE_CURRENT_SOURCE_DIR}/i18n/aurelex_ja.qm"
)
target_include_directories(aurelex PRIVATE
    "${CARVE_DIR}"
    "${ENGINE_SRC}/src"
    "${ENGINE_SRC}/src/common"
    "${ENGINE_SRC}/src/dict"
    "${ENGINE_SRC}/src/dict/utils"
    "${ENGINE_SRC}/src/audio"
    "${VCPKG_ANDROID_ROOT}/include"
)
# In-process engine deps: the carve's own private deps must be re-listed for the
# final link (they are not propagated from an OBJECT library).
target_link_libraries(aurelex PRIVATE
    Qt6::Core Qt6::Gui Qt6::Xml Qt6::Concurrent
    Qt6::Qml Qt6::Quick Qt6::QuickControls2 Qt6::WebView Qt6::Network
    z bz2 lzma lzo2 fmt
    # Dictionary Client format deps (static)
    zim icui18n icuuc icudata zstd eb hunspell-1.7 vorbisfile vorbis ogg
    # Dictionary Client 0.0.6: OCR (static Tesseract + Leptonica)
    tesseract leptonica jnigraphics
)

# 16 KB page-size compliance (support-16kb-pages): align ELF LOAD segments to
# 16 KB. No-op under NDK r28+ (the default there), so with NDK r30 this only
# guards against a future toolchain downgrade: an older NDK would otherwise
# silently ship 4 KB-aligned libraries that Play rejects for API 35+ targets.
target_link_options(aurelex PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384"
)

qt_add_qml_module(aurelex
    URI Aurelex
    VERSION 1.0
    QML_FILES
        main.qml
        )

set(PROGRAM_FILES_ROOT "/data/data/com.mohsen.dictionaryclient/files")

# The carve needs bionic's iconv.h for android (design D6: no vcpkg libiconv on
# android; bionic provides iconv at API 28+). The Qt android toolchain doesn't
# add the NDK sysroot include automatically; add it for the carve build here.
set(_ndk_inc "${ANDROID_NDK_ROOT}/toolchains/llvm/prebuilt/windows-x86_64/sysroot/usr/include")
if(NOT EXISTS "${_ndk_inc}/iconv.h")
    set(_ndk_inc "${ANDROID_NDK_ROOT}/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include")
endif()
if(EXISTS "${_ndk_inc}/iconv.h")
    target_include_directories(aurelex_carve PRIVATE "${_ndk_inc}")
endif()

# Dictionary Client 0.0.9: GNU libiconv (static, tools/deps/.../include/gnu-iconv)
# replaces bionic's iconv for the engine. Bionic knows only UTF-8/16/32, ASCII and
# Latin-1, so every BGL (CP1252/CP1256/...) failed with "Can't initialize iconv
# conversion: Invalid argument". Its header maps iconv_* to libiconv_*, so the
# engine calls the bundled converters, never bionic's.
target_include_directories(aurelex_carve BEFORE PRIVATE "${VCPKG_ANDROID_ROOT}/include/gnu-iconv")
target_include_directories(aurelex BEFORE PRIVATE "${VCPKG_ANDROID_ROOT}/include/gnu-iconv")
target_link_libraries(aurelex PRIVATE "${VCPKG_ANDROID_ROOT}/lib/libiconv.a")

set_target_properties(aurelex PROPERTIES
    QT_ANDROID_PACKAGE_SOURCE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/android"
)

# Android OpenSSL. Qt's TLS on Android is the OpenSSL backend, which dlopen()s
# libcrypto_3.so / libssl_3.so at run time -- and the Qt android kit does NOT
# ship them. Without these the app has NO working TLS: every
# QNetworkAccessManager HTTPS request fails with "TLS initialization failed".
# The WebView is unaffected (Chromium bundles its own TLS), which is why this
# only surfaced when the remote catalog introduced the first Qt-network HTTPS
# call. The prebuilt OpenSSL 3 libs are vendored in app/openssl/<abi> (see
# app/openssl/README.md for provenance and licence); QT_ANDROID_EXTRA_LIBS makes
# androiddeployqt copy them into the APK's lib/<abi>/.
#
# Gated on ANDROID: ANDROID_ABI is only set by the Android toolchain, and these
# libraries are an Android-runtime concern only. Configuring this file with any
# other toolchain must not trip the fatal check below.
# Dictionary Client 0.0.6: OpenSSL dropped (no online catalog; OCR language
# packs download through Android's own HTTPS stack).
# NOTE: qt_add_apk_target is absent from the installed Qt 6.9.3 carve subset
# (no Qt6AndroidDeployQt cmake package). The APK is packaged manually with
# androiddeployqt (see README notes).