cd /workspace/projects/97b14721-7a2d-47e6-b3e8-8970a248cc33/work
mkdir -p /tmp/dc-build-qtquick; bash logs/build-native.sh > logs/build-0.0.9-native-6.log 2>&1
grep BUILD_RC logs/build-0.0.9-native-6.log
grep -q "BUILD_RC=0" logs/build-0.0.9-native-6.log || exit 1
bash logs/release-0.0.9.sh > logs/release-0.0.9c.log 2>&1
tail -3 logs/release-0.0.9c.log
