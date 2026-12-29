#!/usr/bin/env bash
./gradlew connectedDebugAndroidTest --console=plain > test.log 2>&1
code=$?
tail -n 40 test.log
adb logcat -d -s TXXTEST | tail -n 60 > pkg.log
cat pkg.log
esc() { sed ':a;N;$!ba;s/%/%25/g;s/\r//g;s/\n/%0A/g'; }
if [ $code -ne 0 ]; then
  echo "::error title=Emulator test::$( (grep -E 'Error|FAIL|failed|Exception' -A4 test.log | head -40; tail -n 25 pkg.log) | esc)"
else
  echo "::notice title=pkg output::$(tail -n 25 pkg.log | esc)"
fi
exit $code
