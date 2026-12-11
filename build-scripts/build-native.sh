# Configure + compile the native app lib in resumable chunks (same flags as build.ps1).
source /workspace/projects/97b14721-7a2d-47e6-b3e8-8970a248cc33/work/logs/env.sh
cd $W/aurelex
B=$W/aurelex/build-qtquick
if [ ! -f $B/build.ninja ] || [ "$1" = "reconf" ]; then
cmake -S app -B $B -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE=$AURELEX_QT_BASE/android_arm64_v8a/lib/cmake/Qt6/qt.toolchain.cmake \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-30 -DQT_ANDROID_PLATFORM=30 \
  -DQT_HOST_PATH=$AURELEX_QT_HOST -DQT_BASE=$AURELEX_QT_BASE -DVCPKG_BASE=$AURELEX_VCPKG_BASE \
  -DANDROID_NDK_ROOT=$AURELEX_NDK_ROOT -DQT_ANDROID_SDK_ROOT=$AURELEX_ANDROID_SDK \
  -DQT_ANDROID_NDK_ROOT=$AURELEX_NDK_ROOT -DQT_ANDROID_BUILD_TOOLS_VERSION=36.0.0 \
  -DCMAKE_BUILD_TYPE=Release || exit 1
fi
timeout ${BUILD_TIMEOUT:-1100} cmake --build $B --target ${TARGET:-aurelex} -j 2 -- -k 0
echo "BUILD_RC=$?"
