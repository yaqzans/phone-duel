#!/bin/bash
# Walks through the real screens on the connected phone. Refuses to touch anything unless the game is in front.
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1
# Two phones plugged in? Say which: SERIAL=... bash scripts/phone_walk.sh
A="/d/Android/sdk/platform-tools/adb.exe${SERIAL:+ -s $SERIAL}"; PKG=com.yaqzans.phoneduel; OUT=runs/phone/walk-$(date +%H%M%S); mkdir -p $OUT; echo "pictures in $OUT"
ours(){ $A shell dumpsys window | grep mCurrentFocus | grep -q "$PKG" || { echo "STOP: the game is not in front"; exit 1; }; }
snap(){ ours; $A exec-out screencap -p > "$OUT/$1.png"; }
TALL=$($A shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | cut -dx -f2 | tr -d '\r')
tap(){ ours; $A shell input tap $(($1 * 3)) $(((TALL - 2340) / 2 + $2 * 3)); sleep "$3"; }
key(){ ours; $A shell input keyevent "$1"; sleep "$2"; }
# Always quiet: somebody is sitting next to that phone.
$A shell am start -W -n $PKG/.MainActivity --ez quiet true | grep TotalTime; sleep 1.5; snap n1
tap 93 490 1; snap n2; key 4 1; tap 267 490 2; snap n3; key 4 1
tap 180 340 2; snap n4
# Over the USB cable, so it works whatever network the phone is on.
# The port this app itself listens on (other apps listen too).
APPID=$($A shell cmd package list packages -U $PKG | grep -oE "uid:[0-9]+" | cut -d: -f2)
PORT=$((16#$($A shell cat /proc/net/tcp /proc/net/tcp6 | tr -d '\r' | awk -v u="$APPID" '$4=="0A" && $8==u {n=split($2,a,":"); print a[n]}' | tail -1)))
$A forward tcp:5047 tcp:$PORT >/dev/null
(python scripts/pc_bot.py 11 0 5047 > $OUT/bot.log 2>&1 &); sleep 4; snap n5
tap 180 628 2; snap n6
# Only press volume when the game will catch it, or it changes the phone's real volume.
$A logcat -d -s PhoneDuel | tail -1 | grep -q "POINT AT" && { key 25 1; snap n7; }
sleep 6; snap n8; $A forward --remove tcp:5047; cut -c1-150 $OUT/bot.log
