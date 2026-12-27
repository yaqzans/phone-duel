#!/bin/bash
# Starts all six games on the connected phone against the PC, as far as a phone on a desk can go: connect, pick, point.
# Dropping and raising an arm needs an arm. Muted.
# Half the games are picked on the phone, half by the PC, because both can. Usage: SERIAL=... bash scripts/phone_games.sh
cd "$(dirname "$0")/.."; export MSYS_NO_PATHCONV=1
A="/d/Android/sdk/platform-tools/adb.exe${SERIAL:+ -s $SERIAL}"; P=com.yaqzans.phoneduel; O=runs/phone/games; mkdir -p $O; BAD=0
ours(){ $A shell dumpsys window | grep mCurrentFocus | grep -q "$P/" || { echo "STOP: the game is not in front"; exit 1; }; }
tap(){ ours; $A shell input tap $(($1 * 3)) $((30 + $2 * 3)); }
last(){ $A logcat -d -s PhoneDuel | grep "screen:" | tail -1 | sed 's/.*screen: //' | tr -d '\r'; }
saw(){ for i in $(seq 1 24); do $A logcat -d -s PhoneDuel | grep -qiE "$1" && return 0; sleep 0.25; done; echo "  did not see: $1, last screen: $(last)"; BAD=$((BAD + 1)); return 1; }
for perm in NEARBY_WIFI_DEVICES BLUETOOTH_SCAN BLUETOOTH_ADVERTISE BLUETOOTH_CONNECT ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do $A shell pm grant $P android.permission.$perm >/dev/null 2>&1; done
APPID=$($A shell cmd package list packages -U $P | grep -oE "uid:[0-9]+" | cut -d: -f2)
while read -r -u 3 who mode x y; do
  $A logcat -c; $A shell am force-stop $P; $A shell am start -W -n $P/.MainActivity --ez quiet true >/dev/null; sleep 1.3
  tap 180 340; sleep 1.2
  PORT=$((16#$($A shell cat /proc/net/tcp /proc/net/tcp6 | tr -d '\r' | awk -v u="$APPID" '$4=="0A" && $8==u {n=split($2,a,":"); print a[n]}' | tail -1)))
  $A forward tcp:5047 tcp:$PORT >/dev/null
  python scripts/pc_bot.py 25 900 5047 $([ $who = pc ] && echo ${mode^^}) > $O/$mode.log 2>&1 & BOT=$!
  if [ $who = pc ]; then saw "screen: picker" && { sleep 1.5; $A exec-out screencap -p > $O/pick-$mode.png; }
  else sleep 1.8; tap 180 628; sleep 1.1; tap $x $y; sleep 1; $A exec-out screencap -p > $O/pick-$mode.png; tap 180 655; fi
  if saw "screen: (PC BOT|POINT)"; then
    $A shell dumpsys gfxinfo $P reset >/dev/null; sleep 1.2; mkdir -p runs/smooth; $A shell dumpsys gfxinfo $P > runs/smooth/point.txt
    ours; $A shell input keyevent 25; saw "cue: MARKED"; sleep 0.8; $A exec-out screencap -p > $O/$mode.png
  fi
  grep -q "'mode': '${mode^^}'" $O/$mode.log || { echo "  WRONG GAME for $mode"; BAD=$((BAD + 1)); }
  echo "$mode picked by $who: phone shows '$(last)', PC got $(grep -c "'mode': '${mode^^}'" $O/$mode.log) $mode round"
  kill $BOT 2>/dev/null; $A forward --remove tcp:5047; $A logcat -d -b crash | grep -c "$P" | sed 's/^0$//; s/^\([1-9].*\)/  CRASH LINES: \1/' | grep . 
done 3<<'LIST'
phone quick 180 246
pc fake
phone rusty 267 396
pc eye
phone noon 93 396
pc standoff
LIST
python scripts/smooth.py point; $A shell am force-stop $P; $A shell cmd media_session volume --stream 3 --get | tail -1; echo "problems: $BAD"; exit $BAD
