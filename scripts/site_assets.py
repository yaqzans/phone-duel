"""Icon, fonts, sounds and the link preview picture for the website, all taken from the app."""
import math, subprocess
from pathlib import Path
from fontTools import subset
from fontTools.ttLib import TTFont

D = Path("docs"); A = Path("app/src/main/assets/fonts"); R = Path("app/src/main/res/raw")
(D / "fonts").mkdir(parents=True, exist_ok=True); (D / "sounds").mkdir(exist_ok=True)
c = lambda x, y, r, f: f'<circle cx="{x:.1f}" cy="{y:.1f}" r="{r}" fill="{f}"/>'
p = lambda r, d: (r * math.cos(math.radians(d)), r * math.sin(math.radians(d)))
s = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="-200 -200 400 400"><rect x="-200" y="-200" width="400" height="400" rx="88" fill="#FF5B2E"/>' + c(0, 0, 150, "#1B1A1F")
s += "".join(c(*p(159, -60 + 60 * i), 24, "#FF5B2E") for i in range(6))
s += "".join((c(*p(90, -90 + 60 * i), 40, "#0C0B0F") if i == 1 else c(*p(90, -90 + 60 * i), 40, "#F2BE4B") + c(*p(90, -90 + 60 * i), 32, "#B97E1C") + c(*p(90, -90 + 60 * i), 29, "#F2BE4B")) for i in range(6))
(D / "icon.svg").write_text(s + c(0, 0, 22, "#3A3842") + "</svg>\n", encoding="utf-8")
for f in ("anton", "ultra", "smokum", "bevan", "yellowtail", "bowlby"):
    font = TTFont(A / f"{f}.ttf"); o = subset.Options(); o.flavor = "woff"; o.layout_features = ["*"]
    sub = subset.Subsetter(o); sub.populate(unicodes=range(0x20, 0x17F)); sub.subset(font); font.flavor = "woff"; font.save(D / "fonts" / f"{f}.woff")
for name, src in dict(bell="bell", shot="shot", win="win", die="die", tick="tick", set="set", nope="cluck", fake="fake_low").items():
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(R / f"{src}.ogg"), "-ac", "1", "-b:a", "80k", str(D / "sounds" / f"{name}.mp3")], check=True)
print("fonts", sum(f.stat().st_size for f in (D / "fonts").iterdir()) // 1024, "KB, sounds", sum(f.stat().st_size for f in (D / "sounds").iterdir()) // 1024, "KB")
