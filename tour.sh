#!/bin/bash
cd /home/raj/NoteSphere; ADB=~/Android/platform-tools/adb
./dev.sh build 2>&1 | grep -E "^e:|FAILED"; ./dev.sh install >/dev/null; $ADB shell am force-stop app.notesphere.debug; $ADB shell input keyevent KEYCODE_WAKEUP
timeout 200 $ADB shell "am instrument -w -e class app.notesphere.VisualTour app.notesphere.debug.test/androidx.test.runner.AndroidJUnitRunner" 2>&1 | grep -vE "^\s+at (org|java|android|androidx|kotlin|junit)|^$" | head -8 | cut -c1-250
mkdir -p build-output/tour; rm -f build-output/tour/*.png
for f in $($ADB shell "run-as app.notesphere.debug ls files/shots" | tr -d '\r' | grep tour_); do $ADB exec-out "run-as app.notesphere.debug cat files/shots/$f" > build-output/tour/$f; done
python3 - <<'PY'
from PIL import Image
import glob
d="/home/raj/NoteSphere/build-output/tour/"; fs=sorted(glob.glob(d+"tour_*.png"))
for i in range(0,len(fs),4):
    ims=[Image.open(f).resize((300,668)) for f in fs[i:i+4]]; s=Image.new("RGB",(300*len(ims),668))
    for k,im in enumerate(ims): s.paste(im,(k*300,0))
    s.save(d+"sheet%d.png"%(i//4))
print(len(fs),"shots")
PY
