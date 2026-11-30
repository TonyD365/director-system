#!/usr/bin/env python3
"""Generates the textures, models and blockstates (they are committed; run this after changing the look).
   python3 scripts/gen_assets.py   (needs Pillow)"""
import json, os
from PIL import Image, ImageDraw, ImageFont

A = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/directorsystem")
def p(*a): 
    f = os.path.join(A, *a); os.makedirs(os.path.dirname(f), exist_ok=True); return f
def font(sz):
    for n in ("/System/Library/Fonts/Supplemental/Arial Bold.ttf", "/System/Library/Fonts/Supplemental/Arial.ttf", "DejaVuSans-Bold.ttf"):
        try: return ImageFont.truetype(n, sz)
        except Exception: pass
    return ImageFont.load_default(size=sz)

ORANGE, GREEN, OFF = (255, 138, 31), (46, 232, 106), (58, 60, 66)
BODY, DARKB, BTN = (38, 40, 46), (24, 25, 29), (64, 67, 76)

# ---- camera textures (16x16) ----
im = Image.new("RGB", (16, 16), BODY); d = ImageDraw.Draw(im)
for i in range(0, 16, 4): d.line([(0, i), (15, i)], fill=(44, 46, 53))
d.rectangle([0, 0, 15, 0], fill=DARKB); im.save(p("textures/block/camera.png"))
for name, c in (("off", OFF), ("pvw", GREEN), ("pgm", ORANGE)):
    im = Image.new("RGB", (16, 16), c); d = ImageDraw.Draw(im)
    if name != "off": d.rectangle([3, 3, 12, 12], fill=tuple(min(255, v + 40) for v in c))
    im.save(p(f"textures/block/lamp_{name}.png"))

im = Image.new("RGB", (16, 16), (72, 75, 84)); d = ImageDraw.Draw(im)
for i in range(0, 16, 4): d.line([(i, 0), (i, 15)], fill=(62, 65, 73))
im.save(p("textures/block/steel.png"))
im = Image.new("RGB", (16, 16), (8, 11, 20)); d = ImageDraw.Draw(im); d.rectangle([3, 3, 12, 12], outline=(18, 26, 48)); d.rectangle([4, 4, 6, 5], fill=(60, 80, 120)); im.save(p("textures/block/lens.png"))
im = Image.new("RGB", (16, 16), (16, 34, 62)); d = ImageDraw.Draw(im); d.rectangle([1, 1, 14, 14], outline=(30, 60, 100)); im.save(p("textures/block/viewfinder.png"))

# ---- desk top panel (384x256 px = 3 x 2 blocks, 128 px per block) and its control layout ----
CONTROLS = []
def ctl(id, kind, x, y, w, h, hint): CONTROLS.append({"id": id, "kind": kind, "x": x, "y": y, "w": w, "h": h, "hint": hint})
im = Image.new("RGB", (384, 256), (34, 36, 42)); d = ImageDraw.Draw(im); f = font(8); fs = font(7)
WHITE = (235, 235, 240)
def btn(x, y, w, h, c=BTN, ol=None): d.rectangle([x, y, x + w - 1, y + h - 1], fill=c, outline=ol)
def label(x, y, t, c=WHITE, ft=None): d.text((x, y), t, fill=c, font=ft or f)
def frame(x, y, w, h, title):
    d.rectangle([x, y, x + w - 1, y + h - 1], outline=(18, 19, 22), width=1); label(x + 4, y + 2, title, (150, 154, 166), fs)
label(8, 14, "LIVE DIRECTOR", (150, 154, 166), font(11)); label(8, 30, "Right-click a control. Scroll over faders.", (110, 114, 124), fs)
label(4, 63, "PGM", (255, 138, 31), fs); label(4, 87, "PVW", (46, 232, 106), fs)
for i in range(17):
    x = 28 + 20 * i; t = str(i + 1) if i < 16 else "BLK"
    btn(x, 58, 18, 20, (70, 52, 36), (140, 82, 30)); btn(x, 82, 18, 20, (40, 66, 50), (40, 130, 78))
    for y in (58, 82): label(x + (2 if i == 16 else (4 if i < 9 else 1)), y + 6, t, WHITE, fs)
    ctl(f"pgm.{i}", "button", x, 58, 18, 20, "Program: " + ("black" if i == 16 else f"camera {i+1}"))
    ctl(f"pvw.{i}", "button", x, 82, 18, 20, "Preview: " + ("nothing" if i == 16 else f"camera {i+1}"))
for i, (id, t, c, hint) in enumerate((("cut", "CUT", BTN, "Cut: swap preview and program"), ("auto", "AUTO", BTN, "Auto: mix preview onto program (1 s)"), ("ftb", "FTB", (96, 36, 36), "Fade to black"))):
    x = 8 + 56 * i; btn(x, 112, 52, 34, c); label(x + 12, 124, t); ctl(id, "button", x, 112, 52, 34, hint)
btn(358, 112, 16, 134, (20, 21, 25)); label(342, 104, "T-BAR", (150, 154, 166), fs); ctl("tbar", "fader", 358, 112, 16, 134, "T-bar: mix preview onto program (top = done)")
frame(4, 154, 184, 96, "ON-AIR GRAPHICS")
for i, name in enumerate(("LOWER 3RD", "LOGO", "TITLE", "TICKER")):
    y = 168 + 20 * i; label(8, y + 6, name, WHITE, fs)
    btn(54, y, 26, 18, (40, 42, 48), (80, 82, 90)); label(59, y + 5, "ON", WHITE, fs); ctl(f"gfx.toggle.{i}", "button", 54, y, 26, 18, name.title() + " on/off")
    btn(84, y, 14, 18, (60, 60, 66)); ctl(f"gfx.color.{i}", "button", 84, y, 14, 18, name.title() + " colour")
    if i == 0:
        btn(102, y, 40, 18, (24, 25, 29), (80, 82, 90)); btn(144, y, 40, 18, (24, 25, 29), (80, 82, 90))
        ctl("gfx.text.0", "text", 102, y, 40, 18, "Lower third: name (click to type)"); ctl("gfx.text.1", "text", 144, y, 40, 18, "Lower third: second line (click to type)")
        label(105, y + 5, "NAME", (130, 134, 144), fs); label(147, y + 5, "LINE 2", (130, 134, 144), fs)
    else:
        btn(102, y, 82, 18, (24, 25, 29), (80, 82, 90)); ctl(f"gfx.text.{i+1}", "text", 102, y, 82, 18, name.title() + " text (click to type)"); label(105, y + 5, "TEXT", (130, 134, 144), fs)
frame(192, 112, 160, 138, "CAMERA CONTROL")
btn(196, 126, 18, 18); label(202, 131, "<", WHITE); ctl("ptz.prev", "button", 196, 126, 18, 18, "Previous camera")
btn(262, 126, 18, 18); label(268, 131, ">", WHITE); ctl("ptz.next", "button", 262, 126, 18, 18, "Next camera")
btn(292, 126, 40, 18); label(299, 131, "HOME", WHITE, fs); ctl("ptz.home", "button", 292, 126, 40, 18, "Reset this camera: centre, zoom out")
d.ellipse([196, 156, 276, 236], fill=(20, 21, 25), outline=(80, 82, 90)); d.ellipse([226, 186, 246, 206], fill=(60, 62, 70)); label(228, 238, "PAN / TILT", (150, 154, 166), fs)
ctl("ptz.stick", "stick", 196, 156, 80, 80, "Pan / tilt: click towards a side to nudge, scroll to zoom")
d.rectangle([286, 150, 300, 240], fill=(20, 21, 25)); label(284, 240, "ZOOM", (150, 154, 166), fs); ctl("ptz.zoom", "fader", 286, 150, 14, 90, "Zoom (top = in)")
im.save(p("textures/block/desk_panel.png"))
json.dump({"width": 384, "height": 256, "controls": CONTROLS}, open(p("panel.json"), "w"), indent=1)

# ---- multiview monitor face (480x180 = 3 blocks x 18 block pixels, 10 px per block pixel) ----
im = Image.new("RGB", (480, 180), (14, 15, 19)); d = ImageDraw.Draw(im); f = font(9)
d.rectangle([8, 8, 235, 135], fill=(11, 14, 24), outline=(48, 50, 58)); d.rectangle([244, 8, 471, 135], fill=(11, 14, 24), outline=(48, 50, 58))
label(14, 118, "PVW", GREEN, f); label(250, 118, "PGM", ORANGE, f)
for i in range(16):
    x = 8 + 29 * i; d.rectangle([x, 144, x + 26, 163], fill=(11, 14, 24), outline=(48, 50, 58)); label(x + 8 if i < 9 else x + 4, 166, str(i + 1), (150, 154, 166), font(8))
im.save(p("textures/block/desk_screen.png"))
im = Image.new("RGB", (16, 16), BODY); d = ImageDraw.Draw(im); d.rectangle([0, 0, 15, 1], fill=DARKB); im.save(p("textures/block/desk_body.png"))
im = Image.new("RGB", (16, 16), (28, 29, 34)); d = ImageDraw.Draw(im); d.rectangle([0, 0, 15, 0], fill=(90, 92, 100)); im.save(p("textures/block/key_side.png"))
im = Image.new("RGB", (16, 16), (8, 9, 12)); d = ImageDraw.Draw(im); d.rectangle([0, 0, 15, 15], outline=(30, 32, 38)); im.save(p("textures/block/screen_front.png"))

# ---- remote item (16x16) ----
im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
d.rectangle([5, 6, 10, 15], fill=BODY, outline=(15, 15, 18)); d.line([(6, 6), (6, 1)], fill=(120, 122, 130)); d.rectangle([6, 8, 7, 9], fill=GREEN); d.rectangle([8, 8, 9, 9], fill=ORANGE)
d.rectangle([6, 11, 9, 13], fill=BTN); im.save(p("textures/item/pairing_remote.png"))

# ---- models ----
def el(f, t, tex, uv=None, faces=None):
    e = {"from": f, "to": t, "faces": {}}
    for k in (faces or ["north", "east", "south", "west", "up", "down"]):
        e["faces"][k] = {"texture": tex, "uv": uv or [0, 0, 16, 16]}
    return e
def box(f, t, tex, rot=None, faces=None):
    e = el(f, t, tex, faces=faces)
    if rot: e["rotation"] = {"origin": rot[0], "axis": rot[1], "angle": rot[2]}
    return e
def cam_model(tally):
    els = [
        # tripod: four splayed legs, a spreader ring, a pan-tilt head
        box([7.25, 0, 7.25], [8.75, 10, 8.75], "#s", [[8, 10, 8], "x", 22.5]), box([7.25, 0, 7.25], [8.75, 10, 8.75], "#s", [[8, 10, 8], "x", -22.5]),
        box([7.25, 0, 7.25], [8.75, 10, 8.75], "#s", [[8, 10, 8], "z", 22.5]), box([7.25, 0, 7.25], [8.75, 10, 8.75], "#s", [[8, 10, 8], "z", -22.5]),
        box([5, 3, 5], [11, 3.8, 11], "#s"), box([6, 10, 6], [10, 12, 10], "#c"), box([7.5, 9, 7.5], [8.5, 10, 8.5], "#s"),
        # pan handle
        box([7.6, 10.6, 10], [8.4, 11.4, 16], "#s", [[8, 11, 10], "x", -22.5]),
        # body, rear pack and the transmitter
        box([5, 12, 3], [11, 17, 12], "#c"), box([5.5, 12.5, 12], [10.5, 16.5, 14.5], "#c"),
        box([6, 16.5, 13], [6.8, 22, 13.8], "#c"), box([9.2, 16.5, 13], [10, 22, 13.8], "#c"),
        # lens barrel, zoom ring, hood and dark glass
        box([6, 13, 0], [10, 17, 3], "#c"), box([6.4, 13.4, -3], [9.6, 16.6, 0], "#s"),
        box([5.5, 17, -6], [10.5, 17.6, -3], "#c"), box([5.5, 12.4, -6], [10.5, 13, -3], "#c"),
        box([5.5, 13, -6], [6.1, 17, -3], "#c"), box([9.9, 13, -6], [10.5, 17, -3], "#c"),
        box([6.4, 13.4, -2.9], [9.6, 16.6, -2.8], "#g", faces=["north"]),
        # carry handle
        box([6, 17, 5], [7, 18, 6.5], "#s"), box([9, 17, 5], [10, 18, 6.5], "#s"), box([6, 18, 5], [10, 19, 6.5], "#s"),
        # viewfinder on the left with its stalk and screen
        box([10.5, 15.5, 6], [12, 16.5, 7.5], "#s"), box([11, 16.5, 3.5], [15, 20.5, 9.5], "#c"), box([11.3, 16.8, 9.5], [14.7, 20.2, 9.6], "#v", faces=["south"]),
        # tally lamps: front top, viewfinder, back of the pack: the only parts that change colour
        box([7.2, 17, 3.2], [8.8, 17.8, 4.4], "#lamp"), box([11.8, 20.5, 5], [14.2, 21.1, 7.5], "#lamp"), box([7, 14.5, 14.5], [9, 15.8, 14.6], "#lamp", faces=["south"]),
    ]
    return {"parent": "minecraft:block/block", "textures": {"c": "directorsystem:block/camera", "s": "directorsystem:block/steel", "g": "directorsystem:block/lens", "v": "directorsystem:block/viewfinder",
            "lamp": f"directorsystem:block/lamp_{tally}", "particle": "directorsystem:block/camera"}, "elements": els}
for t in ("off", "pvw", "pgm"):
    json.dump(cam_model(t), open(p(f"models/block/camera_{t}.json"), "w"), indent=1)
state = {"variants": {}}
for i, fc in enumerate(("north", "east", "south", "west")):
    for t in ("off", "pvw", "pgm"):
        state["variants"][f"facing={fc},tally={t}"] = {"model": f"directorsystem:block/camera_{t}", "y": i * 90}
json.dump(state, open(p("blockstates/camera.json"), "w"), indent=1)
def face(t, uv=None): return {"texture": t, **({"uv": uv} if uv else {})}
KEY = 1.5      # key caps stand this many block pixels above the panel
def clip(r, c, rr):
    """Intersection of panel rectangle r=(x,y,w,h) with block (c, rr), as block-pixel (x0, z0, x1, z1) and panel pixels, or None."""
    x0, y0, x1, y1 = r[0], r[1], r[0] + r[2], r[1] + r[3]
    bx0, by0 = c * 128, rr * 128
    ix0, iy0, ix1, iy1 = max(x0, bx0), max(y0, by0), min(x1, bx0 + 128), min(y1, by0 + 128)
    if ix0 >= ix1 or iy0 >= iy1: return None
    return ((ix0 - bx0) / 8, (iy0 - by0) / 8, (ix1 - bx0) / 8, (iy1 - by0) / 8), (ix0, iy0, ix1, iy1)
def panel_uv(pp): return [pp[0] / 384 * 16, pp[1] / 256 * 16, pp[2] / 384 * 16, pp[3] / 256 * 16]
def raised(c, rr, rect, height, top="#p"):
    cl = clip(rect, c, rr)
    if not cl: return None
    (x0, z0, x1, z1), pp = cl
    return {"from": [x0, 10, z0], "to": [x1, 10 + height, z1], "faces": {"up": face(top, panel_uv(pp)), **{k: face("#k", [0, 0, 4, 1]) for k in ("north", "east", "south", "west")}}}
def desk_part(part):
    c, r = part % 3, part // 3
    els = [{"from": [0, 0, 0], "to": [16, 8, 16], "faces": {k: face("#b", [0, 0, 16, 16]) for k in ("north", "east", "south", "west", "down", "up")}},
           {"from": [0, 8, 0], "to": [16, 10, 16], "faces": {"up": face("#p", [c * 16 / 3, r * 8, (c + 1) * 16 / 3, (r + 1) * 8]), **{k: face("#b", [0, 0, 16, 2]) for k in ("north", "east", "south", "west", "down")}}}]
    # raised key caps (they carry the printed labels), the joystick base and section trays
    for ctl_ in CONTROLS:
        rect = (ctl_["x"], ctl_["y"], ctl_["w"], ctl_["h"])
        if ctl_["kind"] in ("button", "text"):
            e = raised(c, r, rect, KEY)
        elif ctl_["kind"] == "stick":
            e = raised(c, r, (ctl_["x"] + 14, ctl_["y"] + 6, ctl_["w"] - 28, ctl_["h"] - 12), 0.8) or None
            e2 = raised(c, r, (ctl_["x"] + 6, ctl_["y"] + 14, ctl_["w"] - 12, ctl_["h"] - 28), 0.8)
            if e2: els.append(e2)
        else:
            e = raised(c, r, (rect[0] - 3, rect[1] - 3, rect[2] + 6, rect[3] + 6), 0.5)   # fader slot surround
        if e: els.append(e)
    for tray in ((4, 154, 184, 96), (192, 112, 160, 138)):
        for edge in ((tray[0], tray[1], tray[2], 2), (tray[0], tray[1] + tray[3] - 2, tray[2], 2), (tray[0], tray[1], 2, tray[3]), (tray[0] + tray[2] - 2, tray[1], 2, tray[3])):
            e = raised(c, r, edge, 0.6)
            if e: els.append(e)
    if r == 1:   # padded front lip
        els.append({"from": [0, 10, 13], "to": [16, 11.2, 16], "faces": {k: face("#k", [0, 0, 16, 2]) for k in ("north", "east", "south", "west", "up")}})
    if r == 0:
        els.append({"from": [5, 10, 1], "to": [11, 12, 3], "faces": {k: face("#b", [0, 0, 4, 2]) for k in ("north", "east", "south", "west", "up", "down")}})
        els.append({"from": [0, 12, 0.5], "to": [16, 30, 3], "faces": {"south": face("#s", [c * 16 / 3, 0, (c + 1) * 16 / 3, 16]), **{k: face("#b", [0, 0, 16, 16]) for k in ("north", "east", "west", "up", "down")}}})
        els.append({"from": [0, 10, 3], "to": [16, 13, 6], "faces": {"up": face("#b", [0, 0, 16, 3]), **{k: face("#b", [0, 0, 16, 3]) for k in ("north", "east", "south", "west")}}})
    return {"parent": "minecraft:block/block", "textures": {"b": "directorsystem:block/desk_body", "p": "directorsystem:block/desk_panel", "s": "directorsystem:block/desk_screen", "k": "directorsystem:block/key_side", "particle": "directorsystem:block/desk_body"}, "elements": els}
for part in range(6):
    json.dump(desk_part(part), open(p(f"models/block/desk_part_{part}.json"), "w"), indent=1)
FAC = ("north", "east", "south", "west")
json.dump({"variants": {f"facing={fc}": {"model": "directorsystem:block/desk_part_1", "y": ((i + 2) % 4) * 90} for i, fc in enumerate(FAC)}}, open(p("blockstates/director_desk.json"), "w"), indent=1)
json.dump({"variants": {f"facing={fc},part={part}": {"model": f"directorsystem:block/desk_part_{part}", "y": ((i + 2) % 4) * 90} for i, fc in enumerate(FAC) for part in range(6)}}, open(p("blockstates/director_desk_part.json"), "w"), indent=1)
screen = {"parent": "minecraft:block/block", "textures": {"b": "directorsystem:block/desk_body", "f": "directorsystem:block/screen_front", "particle": "directorsystem:block/desk_body"},
          "elements": [{"from": [0, 0, 0], "to": [16, 16, 3], "faces": {"south": face("#f", [0, 0, 16, 16]), **{k: face("#b", [0, 0, 16, 3]) for k in ("north", "east", "west", "up", "down")}}}]}
json.dump(screen, open(p("models/block/audience_screen.json"), "w"), indent=1)
json.dump({"variants": {f"facing={fc}": {"model": "directorsystem:block/audience_screen", "y": ((i + 2) % 4) * 90} for i, fc in enumerate(FAC)}}, open(p("blockstates/audience_screen.json"), "w"), indent=1)
json.dump({"parent": "directorsystem:block/audience_screen"}, open(p("models/item/audience_screen.json"), "w"))
json.dump({"parent": "directorsystem:block/camera_off"}, open(p("models/item/camera.json"), "w"))
json.dump({"parent": "directorsystem:block/desk_part_1"}, open(p("models/item/director_desk.json"), "w"))
json.dump({"parent": "minecraft:item/handheld", "textures": {"layer0": "directorsystem:item/pairing_remote"}}, open(p("models/item/pairing_remote.json"), "w"))

# ---- mod icon ----
im = Image.new("RGB", (128, 128), (24, 25, 29)); d = ImageDraw.Draw(im)
d.rounded_rectangle([14, 38, 100, 92], 8, fill=(52, 55, 64)); d.rectangle([84, 52, 118, 78], fill=(40, 42, 49)); d.ellipse([92, 56, 112, 76], fill=(15, 16, 20))
d.ellipse([22, 46, 40, 64], fill=ORANGE); d.ellipse([46, 46, 64, 64], fill=GREEN); d.line([(30, 38), (22, 14)], fill=(130, 132, 140), width=3); d.line([(52, 38), (60, 14)], fill=(130, 132, 140), width=3)
im.save(p("icon.png"))
print("done")
