#!/bin/bash
# ./scripts/perf.sh  -> for N in 100 500 1000 2000: generate the workspace, run the scripted pan/zoom sweep, print frame statistics + gfxinfo jank.
ADB=~/Android/platform-tools/adb
for N in "${@:-100 500 1000 2000}"; do
  for n in $N; do
    $ADB shell am force-stop app.notesphere.debug; $ADB logcat -c
    $ADB shell am start -n app.notesphere.debug/app.notesphere.MainActivity --ei stress $n --es perf "N$n" >/dev/null
    sleep $((6 + 12)); $ADB logcat -d -s NSPERF | grep "N$n" | tail -1 | sed 's/.*NSPERF *: //'
  done
done
