#!/bin/bash
# Screenshots and videos for the website, drawn by the real app, no phone needed. Results go to docs/.
cd "$(dirname "$0")/.."; export GRADLE_USER_HOME="$(pwd -W)/.gradle-home"
mkdir -p docs/shots runs/site
if [ "$1" != "encode" ]; then SITE_MEDIA=1 ./gradlew --console=plain testDebugUnitTest --tests '*SiteMedia*' --rerun-tasks -x lint > runs/site/build.log 2>&1 || { grep -E "^e: |FAILED|Error" -A3 runs/site/build.log | head -20; exit 1; }; fi
R=app/src/main/res/raw; F="ffmpeg -v error -y"
BT="scale=out_color_matrix=bt709:out_range=tv"; TAG="-colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv"
V="-f rawvideo -pix_fmt bgra -s 720x1560 -r 30"
# When each sound starts, in milliseconds, matching the cuts in SiteMedia.trailer
python - <<'PY'
import subprocess
cuts=[4.2,2.2,2.2,3.0,.6,1.0,2.0,4.4,2.4,2.9,2.6,2.0]; at=[0]
for c in cuts: at.append(at[-1]+c)
home,mark,ready,dark,draw,bang,win,replay,wanted,modes,saloon,end=[int(a*1000) for a in at[:12]]
R="app/src/main/res/raw/"
s=[("theme",0,.8,4.6)]+[("empty",1400+int(110*i**1.35),.5,None) for i in range(10)]+[("lock",mark+1300,1,None),("set",ready+1500,.9,None)]+[("tick",dark+700+i*800,.8,None) for i in range(3)]
s+=[("bell",draw,1,1.2),("shot",bang,1,None),("hit",bang,.8,None),("win",win+100,.85,2.4),("standoff",replay+200,.8,None),("shot",replay+2500,.45,None),("theme",wanted-300,.7,None),("bell",end+200,.6,None)]
a=["ffmpeg","-v","error","-y"]; f=[]
for i,(n,ms,v,cut) in enumerate(s):
    a+=["-i",f"{R}{n}.ogg"]; f.append(f"[{i}]"+(f"atrim=0:{cut},afade=t=out:st={cut-.4}:d=0.4," if cut else "")+f"volume={v},adelay={ms}|{ms}[a{i}]")
f.append("".join(f"[a{i}]" for i in range(len(s)))+f"amix=inputs={len(s)}:normalize=0,alimiter=limit=0.9,atrim=0:{at[-1]},afade=t=out:st={at[-1]-.8}:d=0.8[o]")
subprocess.run(a+["-filter_complex",";".join(f),"-map","[o]","-ac","1","-ar","44100","runs/site/trailer.wav"],check=True); print("trailer",round(at[-1],1),"s")
PY
$F $V -i runs/site/trailer.rgba -i runs/site/trailer.wav -vf "$BT" $TAG -c:v libx264 -preset slow -crf 24 -pix_fmt yuv420p -c:a aac -b:a 96k -movflags +faststart -shortest docs/trailer.mp4 &
$F $V -i runs/site/replay.rgba -vf "scale=540:-2:out_color_matrix=bt709:out_range=tv" $TAG -c:v libx264 -preset slow -crf 24 -pix_fmt yuv420p -an -movflags +faststart docs/replay.mp4 &
$F $V -i runs/site/trailer.rgba -vf "fps=10,scale=260:-1:flags=lanczos" -c:v libwebp -loop 0 -q:v 45 -an docs/demo.webp &
for f in $(ls runs/site/*.png | grep -vE "contact|desktop|d[01].png"); do case $f in *home.png|*replay.png) W=540;; *) W=400;; esac; $F -i "$f" -vf scale=$W:-1:flags=lanczos -c:v libwebp -q:v 84 "docs/shots/$(basename "$f" .png).webp"; done
wait; ls -la docs docs/shots | awk '{print $5,$9}' | column -c 150
