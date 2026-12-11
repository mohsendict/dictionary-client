set -e
cd /workspace/projects/97b14721-7a2d-47e6-b3e8-8970a248cc33/work
source logs/env.sh
source keys/release-env.sh
export AURELEX_JDK17=$JAVA_HOME AURELEX_UNITY_SDK=$AURELEX_ANDROID_SDK AURELEX_VERSION_NAME=0.0.10 AURELEX_VERSION_CODE=10
cd aurelex
pwsh -NoProfile -File app/build.ps1 -Configuration Release -SkipConfigure || echo PS_RC=$?
echo RELEASE_DONE
