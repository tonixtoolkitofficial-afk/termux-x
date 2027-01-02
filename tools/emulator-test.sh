#!/usr/bin/env bash
# Phones that matter here also have the original Termux. Put a stand-in with that id on the
# emulator, so /data/data/com.termux exists and belongs to another app, as on a real phone.
./gradlew assembleDebug -PappId=com.termux --console=plain > stub.log 2>&1 || { tail -n 30 stub.log; exit 1; }
adb install app/build/outputs/apk/debug/app-debug.apk || exit 1
adb shell pm list packages com.termux
./gradlew connectedDebugAndroidTest --console=plain > test.log 2>&1
code=$?
tail -n 40 test.log
adb logcat -d -s TXXTEST TXXCHK | tail -n 150 > pkg.log
cat pkg.log
esc() { sed ':a;N;$!ba;s/%/%25/g;s/\r//g;s/\n/%0A/g'; }
if [ $code -ne 0 ]; then
  echo "::error title=Emulator test::$( (grep -E 'AssertionError|Error|FAIL|failed|Exception' -A10 test.log | head -80; tail -n 60 pkg.log) | esc)"
else
  echo "::notice title=pkg output::$(tail -n 60 pkg.log | esc)"
fi
exit $code
