"""The animated duel at the top of the website and the README: one SVG, no other files.

    python scripts/duel_svg.py            writes docs/duel.svg

A ten second loop, so 1% is a tenth of a second: 34 the bell, 39 the shot, 41 the fall, 78 getting up again.
Every figure stands on 0,0 and faces right. Arms point right in their own space, so 90 degrees is arm down.
"""
from pathlib import Path

INK, CREAM, BRASS, ORANGE, HILL, GROUND = "#1B1A1F", "#FFF3E2", "#F2BE4B", "#FF5B2E", "#E8461F", "#0D0D0D"


def kf(name, *steps):
    """steps: (percent, css, easing out of it)"""
    return f"@keyframes {name}{{" + "".join(f"{p}%{{{css}{';animation-timing-function:' + e if e else ''}}}" for p, css, e in steps) + "}"


rot = lambda d: f"transform:rotate({d}deg)"
mov = lambda x, y, d=0: f"transform:translate({x}px,{y}px) rotate({d}deg)"
OUT, IN, SNAP = "cubic-bezier(.2,.8,.3,1)", "cubic-bezier(.6,0,.9,.5)", "cubic-bezier(.3,1.5,.5,1)"

css = "".join([
    # the winner
    kf("a-up", (0, rot(90), "ease-in-out"), (9, rot(86), "ease-in-out"), (16, rot(91), "ease-in-out"), (25, rot(85), "ease-in-out"), (35.5, rot(89), OUT),
       (38.6, rot(-2), ""), (39, rot(-2), "ease-out"), (40, rot(-15), "ease-out"), (43, rot(-1), "ease-in-out"), (49, rot(0), "ease-in-out"), (54, rot(66), "ease-in-out"),
       (72, rot(64), "ease-in-out"), (79, rot(90), ""), (100, rot(90), "")),
    kf("a-low", (0, rot(-6), ""), (35.5, rot(-8), OUT), (38.6, rot(0), ""), (49, rot(0), "ease-in-out"), (54, rot(-124), "ease-in-out"), (72, rot(-121), "ease-in-out"), (79, rot(-6), ""), (100, rot(-6), "")),
    kf("a-head", (0, rot(0), ""), (49, rot(0), "ease-in-out"), (54, rot(7), ""), (58, rot(7), "ease-out"), (60, rot(3), "ease-in-out"), (72, rot(4), "ease-in-out"), (79, rot(0), ""), (100, rot(0), "")),
    # the loser: slower by a hair, then flat on the back
    kf("b-up", (0, rot(88), "ease-in-out"), (7, rot(92), "ease-in-out"), (14, rot(85), "ease-in-out"), (22, rot(91), "ease-in-out"), (30, rot(84), "ease-in-out"), (36.4, rot(88), OUT),
       (39.6, rot(22), "ease-out"), (42, rot(-60), "ease-out"), (46.5, rot(-104), "ease-out"), (48, rot(-88), "ease-in"), (49.5, rot(-97), ""), (64, rot(-97), "ease-in-out"), (67, rot(-8), "ease-in-out"), (73, rot(-4), "ease-in-out"),
       (80, rot(40), "ease-in-out"), (87, rot(88), ""), (100, rot(88), "")),
    kf("b-low", (0, rot(-5), ""), (36.4, rot(-5), OUT), (39.6, rot(-20), "ease-out"), (47, rot(-8), "ease-in-out"), (64, rot(-6), "ease-in-out"), (67, rot(4), "ease-in-out"), (69, rot(-26), "ease-in-out"), (71, rot(6), "ease-in-out"), (73, rot(-20), "ease-in-out"),
       (87, rot(-5), ""), (100, rot(-5), "")),
    kf("b-body", (0, mov(0, 0), ""), (39.4, mov(0, 0), "ease-out"), (41, mov(10, -4, -9), IN), (46.5, mov(196, -50, -90), "ease-out"), (48, mov(204, -68, -84), "ease-in"), (49.5, mov(208, -50, -90), ""),
       (74, mov(208, -50, -90), "cubic-bezier(.5,0,.3,1)"), (84, mov(0, 0, 4), "ease-in-out"), (86.5, mov(0, 0), ""), (100, mov(0, 0), "")),
    kf("b-leg", (0, rot(0), ""), (41, rot(0), "ease-out"), (45, rot(-38), "ease-in"), (49.5, rot(0), ""), (52, rot(0), "ease-out"), (54, rot(-16), "ease-in"), (56, rot(0), ""), (74, rot(0), "ease-in-out"), (79, rot(-24), "ease-in-out"), (84, rot(0), ""), (100, rot(0), "")),
    # the hat leaves on its own
    kf("b-hat", (0, mov(0, 0), ""), (39.4, mov(0, 0), OUT), (44, mov(170, -66, 170), IN), (49.5, mov(391, 326, 352), "ease-out"), (51, mov(391, 316, 366), "ease-in"), (52.5, mov(391, 326, 360), ""), (85.5, mov(391, 326, 360), OUT),
       (89.5, mov(190, -62, 160), IN), (93, mov(0, 0), "ease-out"), (94, mov(0, -8), "ease-in"), (95, mov(0, 0), ""), (100, mov(0, 0), "")),
    kf("flash", (0, "opacity:0;transform:scale(.3)", "step-end"), (39, "opacity:1;transform:scale(.7)", "ease-out"), (40.2, "opacity:1;transform:scale(1.15)", "step-end"), (41, "opacity:0;transform:scale(1.15)", "step-end"), (100, "opacity:0;transform:scale(.3)", "")),
    kf("ring", (0, "opacity:0;transform:scale(.5)", "step-end"), (34, "opacity:1;transform:scale(.6)", "ease-out"), (38, "opacity:0;transform:scale(1.5)", "step-end"), (100, "opacity:0;transform:scale(.5)", "")),
    kf("buzz", (0, "transform:none", ""), (34, "transform:none", "linear"), (34.5, "transform:translate(2px,2px)", "linear"), (35, "transform:translate(-2px,-2px)", "linear"), (35.5, "transform:translate(2px,-2px)", "linear"), (36, "transform:none", ""), (100, "transform:none", "")),
    kf("lit", (0, "fill:#8FC7C4", "step-end"), (34, f"fill:{BRASS}", "step-end"), (47, "fill:#8FC7C4", ""), (100, "fill:#8FC7C4", "")),
    kf("puff", (0, "opacity:0;transform:translate(0,0) scale(.3)", "step-end"), (57.5, "opacity:1;transform:translate(0,0) scale(.35)", "ease-out"), (66, "opacity:0;transform:translate(46px,-52px) scale(1.5)", ""), (100, "opacity:0;transform:translate(0,0) scale(.3)", "")),
    kf("bell", (0, rot(0), ""), (34, rot(0), "ease-out"), (35, rot(24), "ease-in-out"), (37, rot(-20), "ease-in-out"), (39, rot(15), "ease-in-out"), (41, rot(-10), "ease-in-out"), (43, rot(6), "ease-in-out"), (45, rot(-3), "ease-in-out"), (47, rot(0), ""), (100, rot(0), "")),
    # the cat watches, jumps, and goes back to not caring
    kf("cat", (0, mov(0, 0), ""), (39.2, mov(0, 0), OUT), (41.4, mov(0, -78, -6), IN), (43.8, mov(0, 0), "ease-out"), (44.6, mov(0, -10), "ease-in"), (45.4, mov(0, 0), ""), (49.5, mov(0, 0), "ease-out"), (50.5, "transform:translateY(5px)", "ease-in-out"), (52.5, mov(0, 0), ""), (84, mov(0, 0), "ease-in"), (85, "transform:translateY(5px)", OUT), (87, mov(0, -34), "ease-in"), (89, mov(0, 0), ""), (100, mov(0, 0), "")),
    kf("cat-head", (0, "transform:scaleX(1)", "step-end"), (12, "transform:scaleX(-1)", "step-end"), (23, "transform:scaleX(1)", "step-end"), (46, "transform:scaleX(-1)", "step-end"), (55, "transform:scaleX(1)", "step-end"), (68, "transform:scaleX(-1)", "step-end"), (90, "transform:scaleX(1)", ""), (100, "transform:scaleX(1)", "")),
    kf("tail", (0, rot(0), "ease-in-out"), (50, rot(16), "ease-in-out"), (100, rot(0), "")),
    kf("weed", (0, mov(-140, 0), "linear"), (3, mov(-140, 0), "linear"), (30, mov(1740, 0, 1500), "step-end"), (100, mov(1740, 0, 1500), "")),
    kf("hop", (0, "transform:translateY(0)", "ease-out"), (50, "transform:translateY(-34px)", "ease-in"), (100, "transform:translateY(0)", "")),
    kf("breathe", (0, "transform:none", "ease-in-out"), (50, "transform:translateY(-2.5px)", "ease-in-out"), (100, "transform:none", "")),
])
css += kf("out", (0, "opacity:0", "step-end"), (39.6, "opacity:1", "step-end"), (73, "opacity:0", ""), (100, "opacity:0", "")) + kf("awake", (0, "opacity:1", "step-end"), (39.6, "opacity:0", "step-end"), (73, "opacity:1", ""), (100, "opacity:1", ""))
names = "out awake a-up a-low a-head b-up b-low b-body b-leg b-hat flash ring buzz lit puff bell cat cat-head weed".split()
css += "".join(f".{n}{{animation:{n} 10s infinite}}" for n in names)
css += ".tail{animation:tail 1.9s infinite}.hop{animation:hop .9s infinite}.breathe{animation:breathe 3.3333s infinite}"
# No movement wanted: the moment of the shot, as a still.
css += "@media(prefers-reduced-motion:reduce){*{animation-play-state:paused!important;animation-delay:-4.01s!important}}"


def arm(who, sleeve, skin, extra=""):
    return f'''<g class="{who}-up"><path d="M-4-18Q-21-17-20 2-18 19 0 19L80 14V-14z" fill="{sleeve}"/><g transform="translate(78 0)"><g class="{who}-low">
<path d="M0-14Q-14-13-14 0-13 14 0 14L58 11V-11z" fill="{sleeve}"/><path d="M57-9H70V9H57z" fill="{skin}"/>
<g class="buzz"><rect x="70" y="-19" width="78" height="38" rx="8" fill="{INK}"/><rect class="lit" x="77" y="-14" width="58" height="28" rx="3" fill="#8FC7C4"/><circle cx="141.500" cy="0" r="2.600" fill="{CREAM}"/></g>
<path d="M66-12Q80-17 88-13 93-10 89-6L94-5Q98-2 93 2L93 3Q96 7 90 9L88 10Q88 15 80 14L66 11z" fill="{skin}"/>{extra}</g></g></g>'''


def person(who, skin, dark, top, top2, leg, leg2, shoe, sole, hat, band, face, hair, far):
    foot = lambda x: f'<path d="M{x}-24H{x+38}Q{x+44}-16 {x+62}-13 {x+72}-10 {x+72}-4H{x-3}z" fill="{shoe}"/><path d="M{x-4}-7H{x+73}Q{x+74} 0 {x+68} 0H{x-1}Q{x-5} 0 {x-4}-7z" fill="{sole}"/>'
    hatd = f'''<g transform="translate(4 -424)"><g class="{who}-hat"><path d="M-37 0C-41-26-34-50-18-50-8-50-4-44 3-44 10-44 14-51 24-50 39-48 43-24 40 0z" fill="{hat}"/><path d="M-38-13H41L41 1H-38z" fill="{band}"/>
<path d="M-80-9C-70 3-46-1 2-1 50-1 74 3 86-11 90-13 92-8 88-2 74 14 42 13 2 13-38 13-68 14-82-1-86-7-84-12-80-9z" fill="{hat}"/></g></g>'''
    return f'''<g class="{who}-body"><g transform="translate(-14 -212)"><path d="M-24 0H28L4 192H-42z" fill="{leg2}"/><g transform="translate(-42 212)">{foot(0)}</g></g>
<g transform="translate(8 -212)"><g class="{who}-leg"><path d="M-30 0H36Q44 90 56 192H12Q-4 96-30 0z" fill="{leg}"/><g transform="translate(14 212)">{foot(0)}</g></g></g>
<g class="breathe">{far}<path d="M-46-196C-52-262-52-318-30-344-14-356 18-356 30-342 48-318 50-262 45-196Q0-186-46-196z" fill="{top}"/>{top2}
<path d="M-13-372H17V-342Q2-330-13-342z" fill="{dark}"/>
<g transform="translate(2 -356)"><g class="{who}-head"><g transform="translate(-2 356)">{hair}<path d="M-34-428V-392Q-32-358 4-354 28-352 36-364L39-376Q48-378 48-384L41-398V-428z" fill="{skin}"/>{face}{hatd if who == 'a' else ''}</g></g></g>
<g transform="translate(-2 -318)">{arm(who, "ARM", skin, "FLASH" if who == "a" else "")}</g></g></g>{'' if who == 'a' else f'<g class="breathe">{hatd}</g>'}'''


star = '<g transform="translate(156 0)"><g class="flash" opacity="0"><path d="M0-9 26-40 28-14 74-32 48-4 92 6 47 12 62 42 27 20 14 46 4 14z" fill="#F3E300"/><path d="M4-4 20-17 22-5 46-10 32 1 50 6 28 8 32 21 18 12 10 22 6 7z" fill="#FFF"/></g></g>'
star += f'<g transform="translate(150 0) rotate(96)"><g class="puff" opacity="0" fill="{CREAM}"><circle r="13"/><circle cx="15" cy="-7" r="10"/><circle cx="-12" cy="-9" r="9"/><circle cx="3" cy="-18" r="9"/></g></g>'

A_SKIN, A_TOP = "#E0945A", "#0D4A41"
a = person("a", A_SKIN, "#C27743", A_TOP, f'<path d="M-46-210Q0-198 45-210V-194Q0-182-47-194z" fill="#0A3831"/><path d="M-22-350Q4-326 26-348L30-340Q6-312-28-342z" fill="{BRASS}"/>',
    "#2C3A66", "#212C50", CREAM, "#D9C7A8", CREAM, "#C4141F",
    f'<path d="M25-402h10" stroke="{INK}" stroke-width="4.500" stroke-linecap="round"/><ellipse cx="29" cy="-392" rx="3.600" ry="5" fill="{INK}"/><path d="M28-371Q35-368 39-373" fill="none" stroke="#8A3B22" stroke-width="3.500" stroke-linecap="round"/><path d="M-34-428H12Q10-404-4-398-8-388-6-378-22-368-34-382z" fill="#4A1E16"/><path d="M-6-392q9-3 9 6 0 9-9 9z" fill="{A_SKIN}"/>',
    '<path d="M-30-408C-62-408-74-376-70-344-68-322-58-306-50-300-54-322-46-344-26-366z" fill="#4A1E16"/>',
    f'<path d="M-26-330Q-46-326-62-292L-84-250Q-88-238-78-232L-34-206-24-226-54-250-22-296z" fill="#0A3831"/>').replace("ARM", "#12594E").replace("FLASH", star)

B_SKIN, B_TOP = "#8A4B2F", BRASS
b = person("b", B_SKIN, "#6F3A23", B_TOP, f'<path d="M-49-262Q0-252 47-262V-242Q0-232-49-242zM-48-302Q0-292 46-302V-282Q0-272-50-282z" fill="{CREAM}"/>',
    "#4A1630", "#351022", CREAM, "#C4141F", INK, BRASS,
    f'<path d="M24-404l12 3" stroke="{INK}" stroke-width="5" stroke-linecap="round"/><ellipse class="awake" cx="30" cy="-392" rx="3.600" ry="5" fill="{INK}"/><path class="out" opacity="0" d="M23-398l12 12M35-398l-12 12" stroke="{CREAM}" stroke-width="4" stroke-linecap="round"/><path d="M-35-392V-412C-35-448 41-450 43-412L42-400H2L6-382Q20-384 40-380L38-364Q30-346 6-348-30-350-34-392z" fill="{INK}"/><path d="M27-370h11" stroke="{B_SKIN}" stroke-width="3.500" stroke-linecap="round"/><path d="M-8-396q10-3 10 7 0 9-10 9z" fill="{B_SKIN}"/>',
    "", f'<path d="M-20-332Q-44-326-50-280L-54-226-28-222-20-284z" fill="#D9A234"/><circle cx="-41" cy="-216" r="14" fill="#6F3A23"/>').replace("ARM", "#FFD067")

ring = lambda x, y: f'<g transform="translate({x} {y})"><g class="ring" opacity="0" fill="none" stroke="{CREAM}" stroke-width="7" stroke-linecap="round"><path d="M-46-30Q-62 0-46 30M46-30Q62 0 46 30M-68-44Q-92 0-68 44M68-44Q92 0 68 44"/></g></g>'
cat = f'''<g transform="translate(800 602)"><g class="cat"><g transform="translate(-26 -10)"><path class="tail" d="M0 0Q-34 6-42-20-46-40-34-46" fill="none" stroke="{INK}" stroke-width="10" stroke-linecap="round"/></g>
<path d="M-32 0Q-40-46-10-66H14Q30-40 26 0z" fill="{INK}"/><path d="M2 0V-22M14 0V-22" stroke="#3A3842" stroke-width="2.500"/><g transform="translate(4 -78)"><g class="cat-head"><path d="M-24 8Q-28-10-22-34L-8-21Q2-24 10-21L24-34Q28-10 24 8 16 22 0 22-18 22-24 8z" fill="{INK}"/><ellipse cx="-5" cy="-3" rx="4" ry="5" fill="{BRASS}"/><ellipse cx="14" cy="-3" rx="4" ry="5" fill="{BRASS}"/><path d="M4 6h5l-2.500 3z" fill="#E9967A"/></g></g></g></g>'''
bell = f'''<path d="M704 602V128H722V602zM690 128H846V144H690z" fill="{INK}"/><path d="M716 204 784 140" stroke="{INK}" stroke-width="11"/><path d="M692 118H734V130H692z" fill="{INK}"/>
<g transform="translate(804 156)"><g class="bell"><path d="M-3-14H3V4H-3zM-38 62C-27 48-30 27-27 12-23-6-12-10 0-10S23-6 27 12C30 27 27 48 38 62z" fill="{INK}"/><path d="M-34 54H34" stroke="{BRASS}" stroke-width="4.500"/><circle cy="67" r="8.500" fill="{INK}"/></g></g>'''
weed = f'<g transform="translate(0 566)"><g class="weed"><g class="hop"><g fill="none" stroke="#7A2A12" stroke-width="5" stroke-linecap="round"><circle r="33"/><path d="M-30-10Q0-34 28-14M-32 8Q-4 30 30 12M-12-30Q-24 4-6 32M14-30Q26 0 8 32M-26 18Q2-6 26-18M-22-22Q6-2 24 22"/></g></g></g></g>'

svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="1600" height="680" viewBox="0 0 1600 680" role="img" aria-label="Two people face each other with phones in their hands. A bell rings, both raise their phones, one is faster and the other falls over, hat flying. A cat in the middle jumps."><style>{css}</style>
<rect width="1600" height="680" fill="{ORANGE}"/><g fill="{HILL}"><path d="M30 640V474h96v166zM126 640V500l58-44 58 44V640zM242 640V556h150v84zM1130 640v-74h170v74zM1300 640V516h120v124zM1420 640V440h140v200zM1448 442v-56h38v56z"/></g>
<circle cx="800" cy="600" r="262" fill="{BRASS}"/><circle cx="800" cy="600" r="214" fill="#FFF1C4"/>{bell}
<rect y="600" width="1600" height="80" fill="{GROUND}"/>{weed}{cat}
<g transform="translate(372 602) scale(1.080)">{a}</g><g transform="translate(1228 602) scale(-1.080 1.080)">{b}</g>{ring(378, 398)}{ring(1222, 398)}</svg>
'''
import re
svg = re.sub(r">\s+<", "><", svg)
Path("docs/duel.svg").write_text(svg, encoding="utf-8", newline="\n"); print(len(svg) // 1024, "KB")
