#!/bin/bash
# How long each frame takes on the connected phone, screen by screen. Muted. Usage: SERIAL=... bash scripts/smooth.sh
cd "$(dirname "$0")/.."; export MSYS_NO_PATHCONV=1
A="/d/Android/sdk/platform-tools/adb.exe${SERIAL:+ -s $SERIAL}"; P=com.yaqzans.phoneduel; O=runs/smooth; mkdir -p $O
ours(){ $A shell dumpsys window | grep mCurrentFocus | grep -q "$P/" || { echo "STOP: the game is not in front"; exit 1; }; }
tap(){ ours; $A shell input tap $(($1 * 3)) $((30 + $2 * 3)); }
fresh(){ $A shell am force-stop $P; $A shell am start -W -n $P/.MainActivity --ez quiet true | grep TotalTime; sleep 1.5; }
m(){ ours; $A shell dumpsys gfxinfo $P reset >/dev/null; eval "$2"; $A shell dumpsys gfxinfo $P > $O/$1.txt; $A exec-out screencap -p > $O/$1.png; python scripts/smooth.py $1; }
fresh; m menu "sleep 4"
m spin "for i in 1 2 3; do $A shell input swipe 850 1100 850 1700 90; sleep 1.6; done"
fresh; tap 93 490; sleep 1.5; m poster "sleep 4"
