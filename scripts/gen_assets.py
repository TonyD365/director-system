#!/usr/bin/env python3
"""Generates the models, blockstates, small textures and the panel layouts (committed; run after changing the look).
   python3 scripts/gen_assets.py   (needs Pillow)

Everything on the consoles is real geometry: module plates, key caps, fader slots, joystick bases. The only printed
things are the labels on key caps and plates, which come from one small atlas (labels.png)."""
import json, os
from PIL import Image, ImageDraw, ImageFont

A = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/minecraft_live_director_system")
def p(*a):
    f = os.path.join(A, *a); os.makedirs(os.path.dirname(f), exist_ok=True); return f
def font(sz):
    for n in ("/System/Library/Fonts/Supplemental/Arial Bold.ttf", "/System/Library/Fonts/Supplemental/Arial.ttf", "DejaVuSans-Bold.ttf"):
        try: return ImageFont.truetype(n, sz)
        except Exception: pass
    return ImageFont.load_default(size=sz)
def save(name, im): im.save(p(name))
def solid(name, c, noise=None):
    im = Image.new("RGB", (16, 16), c); d = ImageDraw.Draw(im)
    if noise:
        for i in range(0, 16, 2): d.line([(0, i), (15, i)], fill=noise)
    save(name, im)

ORANGE, GREEN, OFF = (255, 138, 31), (46, 232, 106), (58, 60, 66)
BODY, DARKB = (38, 40, 46), (24, 25, 29)

# ---------------------------------------------------------------- small textures
solid("textures/block/camera.png", BODY, (44, 46, 53))
for name, c in (("off", OFF), ("pvw", GREEN), ("pgm", ORANGE)):
    im = Image.new("RGB", (16, 16), c); d = ImageDraw.Draw(im)
    if name != "off": d.rectangle([3, 3, 12, 12], fill=tuple(min(255, v + 40) for v in c))
    save(f"textures/block/lamp_{name}.png", im)
solid("textures/block/steel.png", (72, 75, 84), (64, 67, 75))
im = Image.new("RGB", (16, 16), (8, 11, 20)); d = ImageDraw.Draw(im); d.rectangle([3, 3, 12, 12], outline=(18, 26, 48)); d.rectangle([4, 4, 6, 5], fill=(60, 80, 120)); save("textures/block/lens.png", im)
im = Image.new("RGB", (16, 16), (16, 34, 62)); d = ImageDraw.Draw(im); d.rectangle([1, 1, 14, 14], outline=(30, 60, 100)); save("textures/block/viewfinder.png", im)
solid("textures/block/desk_body.png", BODY, (30, 32, 37))
solid("textures/block/deck.png", (30, 32, 38), (27, 29, 34))
solid("textures/block/module.png", (44, 47, 55), (41, 44, 52))
solid("textures/block/slot.png", (6, 7, 9))
solid("textures/block/rail.png", (92, 95, 105), (84, 87, 96))
solid("textures/block/lamp_housing.png", (22, 8, 8))
im = Image.new("RGB", (16, 16), (28, 29, 34)); ImageDraw.Draw(im).rectangle([0, 0, 15, 0], fill=(90, 92, 100)); save("textures/block/key_side.png", im)
im = Image.new("RGB", (16, 16), (8, 9, 12)); ImageDraw.Draw(im).rectangle([0, 0, 15, 15], outline=(30, 32, 38)); save("textures/block/screen_front.png", im)

# ---------------------------------------------------------------- label atlas (key caps and plates)
ATLAS = Image.new("RGB", (1024, 1024), (0, 0, 0)); AD = ImageDraw.Draw(ATLAS)
_shelf = {"x": 0, "y": 0, "h": 0}
TILES = {}
CAP = {"pgm": ((74, 52, 38), (255, 200, 150)), "pvw": ((38, 68, 52), (170, 255, 200)), "trans": ((64, 67, 76), (235, 235, 240)), "ftb": ((110, 40, 40), (255, 230, 230)),
       "on": ((46, 48, 54), (235, 235, 240)), "col": ((60, 60, 66), (200, 200, 205)), "text": ((20, 21, 25), (140, 144, 154)), "sel": ((48, 56, 78), (220, 228, 255)),
       "preset": ((58, 62, 78), (225, 230, 245)), "store": ((120, 96, 36), (255, 240, 200)), "plate": ((28, 29, 34), (150, 154, 166)), "title": ((44, 47, 55), (170, 174, 186)),
       "src": ((52, 56, 70), (225, 230, 245))}
def tile(text, style, w, h):
    """Draws a label tile (2 px per panel pixel) once and returns its uv rectangle in 0..16 texture units."""
    key = (text, style, w, h)
    if key in TILES: return TILES[key]
    tw, th = max(8, int(w * 2)), max(8, int(h * 2))
    if _shelf["x"] + tw > 1024: _shelf["x"], _shelf["y"], _shelf["h"] = 0, _shelf["y"] + _shelf["h"], 0
    x, y = _shelf["x"], _shelf["y"]; _shelf["x"] += tw; _shelf["h"] = max(_shelf["h"], th)
    bg, fg = CAP[style]; AD.rectangle([x, y, x + tw - 1, y + th - 1], fill=bg)
    if text:
        size = 11 if style == "plate" else 9 if style == "title" else 13
        f = font(size)
        while f.getlength(text) > tw - 4 and size > 5: size -= 1; f = font(size)
        bb = AD.textbbox((0, 0), text, font=f); AD.text((x + (tw - (bb[2] - bb[0])) / 2 - bb[0], y + (th - (bb[3] - bb[1])) / 2 - bb[1]), text, fill=fg, font=f)
    TILES[key] = [x / 1024 * 16, y / 1024 * 16, (x + tw) / 1024 * 16, (y + th) / 1024 * 16]
    return TILES[key]

# ---------------------------------------------------------------- panel layouts
class Layout:
    def __init__(self, name, cols, rows, main_col):
        self.name, self.cols, self.rows, self.main_col = name, cols, rows, main_col
        self.w, self.h = cols * 128, rows * 128
        self.controls, self.plates, self.titles, self.labels, self.extras = [], [], [], [], []
        self.platePages = []
    def ctl(self, id, kind, x, y, w, h, hint, text="", style="trans", page=-1):
        self.controls.append({"id": id, "kind": kind, "x": x, "y": y, "w": w, "h": h, "hint": hint, "text": text, "style": style, "page": page})
    def plate(self, x, y, w, h, title=None, page=-1):
        self.plates.append((x, y, w, h)); self.titles.append(title or ""); self.platePages.append(page)
    def label(self, x, y, w, h, text, style="plate", page=-1): self.labels.append((x, y, w, h, text, style, page))

desk = Layout("desk", 5, 2, 2)   # 5 wide, 2 deep (VenueSound's VS-24 footprint); graphics and the cue list share one module with a page key
desk.plate(8, 50, 628, 72, "SOURCE BUSES")
desk.label(12, 62, 36, 18, "PGM"); desk.label(12, 92, 36, 18, "PVW")
for i in range(17):
    x = 56 + 31 * i; t = str(i + 1) if i < 16 else "BLK"
    desk.ctl(f"pgm.{i}", "button", x, 62, 28, 22, "Program: " + ("black" if i == 16 else f"camera {i+1}"), t, "pgm")
    desk.ctl(f"pvw.{i}", "button", x, 92, 28, 22, "Preview: " + ("nothing" if i == 16 else f"camera {i+1}"), t, "pvw")
desk.ctl("shift", "button", 586, 62, 46, 52, "SHIFT: the keys switch between cameras 1-16 and 17-32 (lit when program or preview is on the other page)", "SHIFT", "trans")
desk.plate(8, 128, 152, 122, "TRANSITION")
for i, (id, t, st, hint) in enumerate((("cut", "CUT", "trans", "Cut: swap preview and program"), ("auto", "AUTO", "trans", "Auto: mix preview onto program"), ("ftb", "FTB", "ftb", "Fade to black"))):
    desk.ctl(id, "button", 14 + 48 * i, 144, 44, 42, hint, t, st)
for i, (s_, t) in enumerate((("0.5", "0.5s"), ("1", "1s"), ("2", "2s"), ("3", "3s"))):
    desk.ctl(f"rate.{i}", "button", 14 + 36 * i, 192, 33, 24, f"Auto mix length {t}", t, "trans")
desk.ctl("gfx.page", "button", 14, 222, 140, 23, "Swap the module next to the T-bar between the on-air graphics and the cue list", "GRAPHICS / CUES", "sel")
desk.plate(164, 128, 56, 122, "T-BAR")
desk.ctl("tbar", "fader", 184, 146, 16, 98, "T-bar: hold the right button on the handle and move the crosshair (top = done)")
desk.plate(224, 128, 252, 122, "ON-AIR GRAPHICS", 0)
for i, name in enumerate(("LOWER 3RD", "LOGO", "TITLE", "TICKER")):
    y = 150 + 24 * i
    desk.label(228, y + 1, 58, 20, name, page=0)
    desk.ctl(f"gfx.toggle.{i}", "button", 288, y, 30, 21, name.title() + " on/off", "ON", "on", 0)
    desk.ctl(f"gfx.color.{i}", "button", 322, y, 20, 21, name.title() + " colour", "", "col", 0)
    if i == 0:
        desk.ctl("gfx.text.0", "text", 346, y, 62, 21, "Lower third: name (click to type)", "NAME", "text", 0)
        desk.ctl("gfx.text.1", "text", 411, y, 61, 21, "Lower third: second line (click to type)", "LINE 2", "text", 0)
    else:
        desk.ctl(f"gfx.text.{i+1}", "text", 346, y, 126, 21, name.title() + " text (click to type)", "TEXT", "text", 0)
desk.plate(224, 128, 252, 122, "CUE LIST (ON-AIR GRAPHICS)", 1)
for i in range(8):
    desk.ctl(f"cue.{i}", "button", 230 + 58 * (i % 3), 146 + 22 * (i // 3), 54, 19, f"Select cue {i+1}", f"CUE {i+1}", "sel", 1)
desk.ctl("cue.prev", "button", 230, 216, 54, 27, "Select the previous cue", "PREV", "trans", 1)
desk.ctl("cue.next", "button", 288, 216, 54, 27, "Select the next cue", "NEXT", "trans", 1)
desk.ctl("cue.store", "button", 346, 216, 56, 27, "Store the current graphics texts in the selected cue", "STORE", "store", 1)
desk.ctl("cue.go", "button", 406, 146, 66, 63, "GO: take the selected cue on air (lower third, ticker), then step to the next", "GO", "pvw", 1)
desk.ctl("cue.clear", "button", 406, 216, 66, 27, "Clear: all graphics off", "CLEAR", "ftb", 1)
desk.plate(480, 128, 156, 122, "MONITORING")
desk.extras.append(("onair", 484, 148, 64, 24))
desk.extras.append(("timer", 552, 148, 80, 24))
desk.extras.append(("lcd", 484, 176, 148, 30))
desk.label(484, 210, 148, 10, "AUDIENCE SCREENS", "title")
desk.ctl("screen.0", "button", 484, 222, 32, 24, "Audience screens show the program", "PGM", "pgm")
desk.ctl("screen.1", "button", 520, 222, 32, 24, "Audience screens show the preview camera", "PVW", "pvw")
desk.ctl("screen.2", "button", 556, 222, 32, 24, "Audience screens show all cameras", "ALL", "src")
desk.ctl("vol.down", "button", 594, 222, 18, 24, "Audience screen speakers quieter", "-", "trans")
desk.ctl("vol.up", "button", 614, 222, 18, 24, "Audience screen speakers louder", "+", "trans")

ccu = Layout("ccu", 4, 2, 1)
ccu.plate(8, 30, 496, 52, "CAMERA CONTROL UNIT")
ccu.extras.append(("lcd", 16, 40, 480, 38))
ccu.plate(8, 90, 368, 64, "CAMERA SELECT")
for i in range(16):
    ccu.ctl(f"sel.{i}", "button", 16 + 38 * (i % 8), 100 + 26 * (i // 8), 36, 22, f"Control camera {i+1} (of the page showing: SHIFT swaps 1-16 / 17-32)", str(i + 1), "sel")
ccu.ctl("sel.shift", "button", 322, 100, 48, 48, "SHIFT: cameras 1-16 / 17-32 (lit when the selected camera is on the other page)", "SHIFT", "trans")
ccu.plate(8, 160, 150, 92, "")
ccu.label(10, 164, 50, 10, "PAN / TILT", "title")
ccu.ctl("stick", "stick", 60, 182, 50, 50, "Pan / tilt: hold the right button towards a side, scroll to zoom")
ccu.ctl("nudge.up", "button", 62, 162, 46, 18, "Tilt up 1 degree (hold to repeat)", "UP", "trans")
ccu.ctl("nudge.down", "button", 62, 234, 46, 16, "Tilt down 1 degree (hold to repeat)", "DOWN", "trans")
ccu.ctl("nudge.left", "button", 16, 192, 40, 30, "Pan left 1 degree (hold to repeat)", "<", "trans")
ccu.ctl("nudge.right", "button", 114, 192, 40, 30, "Pan right 1 degree (hold to repeat)", ">", "trans")
ccu.ctl("control", "button", 10, 228, 50, 22, "CONTROL: take this camera with the mouse (wheel zoom, W/S track; right-click, Esc or sneak to leave)", "CONTROL", "pvw")
ccu.plate(164, 160, 70, 92, "")
ccu.label(170, 164, 24, 9, "ZOOM", "title"); ccu.label(204, 164, 26, 9, "TRACK", "title")
ccu.ctl("zoom", "fader", 176, 180, 14, 66, "Zoom (top = in)")
ccu.ctl("track", "fader", 210, 180, 14, 66, "Track position (slider) or boom lift (jib); top = far")
ccu.plate(240, 160, 136, 92, "PRESETS")
for i, t in enumerate(("SLOW", "MED", "FAST")):
    ccu.ctl(f"speed.{i}", "button", 246 + 42 * i, 172, 38, 18, f"Preset move speed: {t.lower()}", t, "trans")
for i in range(8):
    ccu.ctl(f"preset.{i}", "button", 246 + 32 * (i % 4), 194 + 22 * (i // 4), 28, 20, f"Preset {i+1}: recall (or store when STORE is armed)", f"P{i+1}", "preset")
ccu.ctl("store", "button", 246, 238, 60, 12, "Arm STORE, then press a preset to save this camera's position", "STORE", "store")
ccu.ctl("home", "button", 312, 238, 60, 12, "Send this camera to its centre position", "HOME", "trans")
ccu.plate(384, 90, 120, 162, "AUDIO")
ccu.ctl("mic.builtin", "button", 392, 108, 104, 28, "Built-in microphone of this camera on / off (the slider has none)", "BUILT-IN MIC", "on")
ccu.ctl("mic.ext", "button", 392, 142, 104, 28, "External microphones bound to this camera on / off", "EXT MICS", "on")
ccu.label(392, 178, 40, 10, "LEVEL", "title")
ccu.ctl("mic.level", "fader", 436, 192, 16, 52, "Microphone level of this camera (top = loud)")

for L in (desk, ccu):
    json.dump({"width": L.w, "height": L.h,
               "controls": [{k: c[k] for k in ("id", "kind", "x", "y", "w", "h", "hint", "text", "style", "page")} for c in L.controls],
               "plates": [{"x": x, "y": y, "w": w, "h": h, "title": t, "page": pg} for (x, y, w, h), t, pg in zip(L.plates, L.titles, L.platePages)],
               "labels": [{"x": x, "y": y, "w": w, "h": h, "text": t, "style": st, "page": pg} for (x, y, w, h, t, st, pg) in L.labels],
               "extras": [{"kind": k, "x": x, "y": y, "w": w, "h": h} for (k, x, y, w, h) in L.extras]},
              open(p(f"panel_{L.name}.json"), "w"), indent=1)

# ---------------------------------------------------------------- console cabinets (everything on top is drawn by the renderer, like StageDesk)
def face(t, uv): return {"texture": t, "uv": uv}
FAC = ("north", "east", "south", "west")
def rot(i): return ((i + 2) % 4) * 90
cabinet = {"parent": "minecraft:block/block", "textures": {"b": "minecraft_live_director_system:block/desk_body", "d": "minecraft_live_director_system:block/deck", "particle": "minecraft_live_director_system:block/desk_body"},
           "elements": [{"from": [0, 0, 0], "to": [16, 8, 16], "faces": {k: face("#b", [0, 0, 16, 16]) for k in ("north", "east", "south", "west", "down", "up")}},
                        {"from": [0, 8, 0], "to": [16, 10, 16], "faces": {"up": face("#d", [0, 0, 16, 16]), **{k: face("#b", [0, 0, 16, 2]) for k in ("north", "east", "south", "west", "down")}}}]}
json.dump(cabinet, open(p("models/block/console_cabinet.json"), "w"), indent=1)
json.dump({"variants": {f"facing={fc}": {"model": "minecraft_live_director_system:block/console_cabinet", "y": rot(i)} for i, fc in enumerate(FAC)}}, open(p("blockstates/director_desk.json"), "w"), indent=1)
json.dump({"variants": {f"facing={fc},part={pt}": {"model": "minecraft_live_director_system:block/console_cabinet", "y": rot(i)} for i, fc in enumerate(FAC) for pt in range(15)}}, open(p("blockstates/director_desk_part.json"), "w"), indent=1)
json.dump({"variants": {f"facing={fc}": {"model": "minecraft_live_director_system:block/console_cabinet", "y": rot(i)} for i, fc in enumerate(FAC)}}, open(p("blockstates/camera_control_unit.json"), "w"), indent=1)
json.dump({"variants": {f"facing={fc},part={pt}": {"model": "minecraft_live_director_system:block/console_cabinet", "y": rot(i)} for i, fc in enumerate(FAC) for pt in range(15)}}, open(p("blockstates/camera_control_unit_part.json"), "w"), indent=1)
json.dump({"parent": "minecraft_live_director_system:block/console_cabinet"}, open(p("models/item/director_desk.json"), "w"))
json.dump({"parent": "minecraft_live_director_system:block/console_cabinet"}, open(p("models/item/camera_control_unit.json"), "w"))
im = Image.new("RGBA", (4, 4), (255, 255, 255, 255)); save("textures/misc/white.png", im)

# ---------------------------------------------------------------- cameras: bases (static) and heads (drawn live, they turn)
def el(f, t, tex, uv=None, faces=None, rot_=None):
    e = {"from": f, "to": t, "faces": {k: {"texture": tex, "uv": uv or [0, 0, 16, 16]} for k in (faces or ["north", "east", "south", "west", "up", "down"])}}
    if rot_: e["rotation"] = {"origin": rot_[0], "axis": rot_[1], "angle": rot_[2]}
    return e

def head_elements():
    return [el([6, 10, 6], [10, 12, 10], "#c"),
            el([7.6, 10.6, 10], [8.4, 11.4, 16], "#s", rot_=[[8, 11, 10], "x", -22.5]),
            el([5, 12, 3], [11, 17, 12], "#c"), el([5.5, 12.5, 12], [10.5, 16.5, 14.5], "#c"),
            el([6, 16.5, 13], [6.8, 22, 13.8], "#c"), el([9.2, 16.5, 13], [10, 22, 13.8], "#c"),
            el([6, 13, 0], [10, 17, 3], "#c"), el([6.4, 13.4, -3], [9.6, 16.6, 0], "#s"),
            el([5.5, 17, -6], [10.5, 17.6, -3], "#c"), el([5.5, 12.4, -6], [10.5, 13, -3], "#c"),
            el([5.5, 13, -6], [6.1, 17, -3], "#c"), el([9.9, 13, -6], [10.5, 17, -3], "#c"),
            el([6.4, 13.4, -2.9], [9.6, 16.6, -2.8], "#g", faces=["north"]),
            el([6, 17, 5], [7, 18, 6.5], "#s"), el([9, 17, 5], [10, 18, 6.5], "#s"), el([6, 18, 5], [10, 19, 6.5], "#s"),
            el([10.5, 15.5, 6], [12, 16.5, 7.5], "#s"), el([11, 16.5, 3.5], [15, 20.5, 9.5], "#c"), el([11.3, 16.8, 9.5], [14.7, 20.2, 9.6], "#v", faces=["south"]),
            el([7.2, 17, 3.2], [8.8, 17.8, 4.4], "#lamp"), el([11.8, 20.5, 5], [14.2, 21.1, 7.5], "#lamp"), el([7, 14.5, 14.5], [9, 15.8, 14.6], "#lamp", faces=["south"])]
def tripod_elements():
    L = [el([7.25, 0, 7.25], [8.75, 10, 8.75], "#s", rot_=[[8, 10, 8], a, ang]) for a, ang in (("x", 22.5), ("x", -22.5), ("z", 22.5), ("z", -22.5))]
    return L + [el([5, 3, 5], [11, 3.8, 11], "#s"), el([7.5, 9, 7.5], [8.5, 10, 8.5], "#s")]
def slider_elements():   # a rail along X with a carriage (the head and a longer rail are drawn live)
    return [el([0, 2, 6], [16, 4, 10], "#s"), el([1, 0, 5], [3, 2, 11], "#c"), el([13, 0, 5], [15, 2, 11], "#c"), el([0, 4, 7], [16, 4.5, 9], "#c")]
def jib_elements():     # the base of a camera crane; the boom turns and tilts live
    return [el([2, 0, 2], [14, 2, 14], "#c"), el([7, 2, 7], [9, 12, 9], "#s"), el([5.5, 12, 5.5], [10.5, 14, 10.5], "#c"), el([4, 2, 4], [12, 3, 12], "#s")]
def crane_elements():   # the base of the crane camera: three legs, a spreader frame and three swivel castors with red wheels; the rest is drawn live
    pts = [(8, 12.3), (4.3, 5.85), (11.7, 5.85)]
    feet = [(8, 15.2), (1.8, 4.4), (14.2, 4.4)]
    out = [el([x - 0.6, 3, z - 0.6], [x + 0.6, 16, z + 0.6], "#c") for x, z in pts]
    out += [el([4.3, 2.6, 5.4], [11.7, 3.4, 6.3], "#s"), el([7.6, 2.6, 6.3], [8.4, 3.4, 12.3], "#s")]
    for (x, z), (fx, fz) in zip(pts, feet):
        out.append(el([min(x, fx) - 0.5, 1.6, min(z, fz) - 0.5], [max(x, fx) + 0.5, 2.4, max(z, fz) + 0.5], "#s"))
        out.append(el([fx - 1, 0, fz - 1], [fx + 1, 1.6, fz + 1], "#w"))
        out.append(el([fx - 0.4, 1.6, fz - 0.4], [fx + 0.4, 2.8, fz + 0.4], "#s"))
        out.append(el([fx + 1, 0.3, fz - 0.3], [fx + 1.6, 1.2, fz + 0.3], "#c"))   # the brake
    return out
TEX = {"w": "minecraft_live_director_system:block/wheel", "c": "minecraft_live_director_system:block/camera", "s": "minecraft_live_director_system:block/steel", "g": "minecraft_live_director_system:block/lens", "v": "minecraft_live_director_system:block/viewfinder"}
def model(els, tally="off"):
    return {"parent": "minecraft:block/block", "textures": {**TEX, "lamp": f"minecraft_live_director_system:block/lamp_{tally}", "particle": "minecraft_live_director_system:block/camera"}, "elements": els}
for t in ("off", "pvw", "pgm"):
    json.dump(model(head_elements(), t), open(p(f"models/block/camera_head_{t}.json"), "w"), indent=1)
for kind, base in (("tripod", tripod_elements()), ("slider", slider_elements()), ("jib", jib_elements())):
    json.dump(model(base), open(p(f"models/block/{kind}_base.json"), "w"), indent=1)
# inventory models: the base with the head on it
json.dump(model(tripod_elements() + head_elements()), open(p("models/item/camera.json"), "w"), indent=1)
json.dump(model([e for e in slider_elements()] + [{**e, "from": [e["from"][0], e["from"][1] - 4, e["from"][2]], "to": [e["to"][0], e["to"][1] - 4, e["to"][2]]} for e in head_elements() if "rotation" not in e]), open(p("models/item/slider_camera.json"), "w"), indent=1)
json.dump(model(jib_elements() + head_elements()), open(p("models/item/jib_camera.json"), "w"), indent=1)
json.dump(model(crane_elements()), open(p("models/block/crane_base.json"), "w"), indent=1)
json.dump(model(crane_elements() + [el([7.4, 16, -12], [8.6, 17.2, 24], "#s"), el([7, 15, -13], [9, 17, -11], "#c")]), open(p("models/item/crane_camera.json"), "w"), indent=1)
im = Image.new("RGBA", (16, 16), (196, 30, 36, 255)); d_ = ImageDraw.Draw(im); d_.rectangle([0, 0, 15, 15], outline=(120, 14, 18)); d_.rectangle([6, 6, 9, 9], fill=(60, 60, 66)); save("textures/block/wheel.png", im)
for block, kind in (("camera", "tripod"), ("slider_camera", "slider"), ("jib_camera", "jib"), ("crane_camera", "crane")):
    json.dump({"variants": {f"facing={fc},tally={t}": {"model": f"minecraft_live_director_system:block/{kind}_base", "y": rot_ if False else ((i + 0) % 4) * 90} for i, fc in enumerate(FAC) for t in ("off", "pvw", "pgm")}}, open(p(f"blockstates/{block}.json"), "w"), indent=1)

# ---------------------------------------------------------------- microphones and headphones
def mic_model(els): return model(els)
shotgun = [el([4, 0, 4], [12, 1, 12], "#s"), el([7.5, 1, 7.5], [8.5, 12, 8.5], "#s"), el([7.2, 11.5, 1], [8.8, 13, 15], "#c"), el([6.8, 11.2, 0], [9.2, 13.4, 4], "#v"), el([7.6, 13, 6], [8.4, 14, 8], "#s")]
boom = [el([3, 0, 3], [13, 1, 13], "#s"), el([7.5, 1, 7.5], [8.5, 15, 8.5], "#s"), el([7.5, 14.5, 2], [8.5, 15.5, 14], "#s"), el([6.5, 12.5, 0.5], [9.5, 15.5, 4.5], "#c"), el([7, 13.5, 0], [9, 14.5, 0.6], "#v")]
lav = [el([6, 0, 6], [10, 1, 10], "#s"), el([7.8, 1, 7.8], [8.2, 8, 8.2], "#c"), el([7.3, 8, 7.3], [8.7, 9.6, 8.7], "#s")]
for name, els in (("shotgun_microphone", shotgun), ("boom_microphone", boom), ("lavalier_microphone", lav)):
    json.dump(model(els), open(p(f"models/block/{name}.json"), "w"), indent=1)
    json.dump({"variants": {"": {"model": f"minecraft_live_director_system:block/{name}"}}}, open(p(f"blockstates/{name}.json"), "w"), indent=1)
    json.dump({"parent": f"minecraft_live_director_system:block/{name}"}, open(p(f"models/item/{name}.json"), "w"))
im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
d.arc([2, 1, 13, 12], 180, 360, fill=(70, 74, 84), width=2); d.rectangle([1, 6, 4, 12], fill=(38, 40, 46), outline=(20, 20, 24)); d.rectangle([11, 6, 14, 12], fill=(38, 40, 46), outline=(20, 20, 24))
d.rectangle([2, 8, 3, 10], fill=ORANGE); save("textures/item/director_headphones.png", im)
json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "minecraft_live_director_system:item/director_headphones"}}, open(p("models/item/director_headphones.json"), "w"))

# ---------------------------------------------------------------- audience / multiview screens
screen = {"parent": "minecraft:block/block", "textures": {"b": "minecraft_live_director_system:block/desk_body", "f": "minecraft_live_director_system:block/screen_front", "particle": "minecraft_live_director_system:block/desk_body"},
          "elements": [{"from": [0, 0, 0], "to": [16, 16, 3], "faces": {"south": face("#f", [0, 0, 16, 16]), **{k: face("#b", [0, 0, 16, 3]) for k in ("north", "east", "west", "up", "down")}}}]}
json.dump(screen, open(p("models/block/audience_screen.json"), "w"), indent=1)
for b in ("audience_screen", "multiview_screen"):
    json.dump({"variants": {f"facing={fc}": {"model": "minecraft_live_director_system:block/audience_screen", "y": rot(i)} for i, fc in enumerate(FAC)}}, open(p(f"blockstates/{b}.json"), "w"), indent=1)
    json.dump({"parent": "minecraft_live_director_system:block/audience_screen"}, open(p(f"models/item/{b}.json"), "w"))

# ---------------------------------------------------------------- remote item and mod icon
im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
d.rectangle([5, 6, 10, 15], fill=BODY, outline=(15, 15, 18)); d.line([(6, 6), (6, 1)], fill=(120, 122, 130)); d.rectangle([6, 8, 7, 9], fill=GREEN); d.rectangle([8, 8, 9, 9], fill=ORANGE)
d.rectangle([6, 11, 9, 13], fill=(64, 67, 76)); save("textures/item/pairing_remote.png", im)
json.dump({"parent": "minecraft:item/handheld", "textures": {"layer0": "minecraft_live_director_system:item/pairing_remote"}}, open(p("models/item/pairing_remote.json"), "w"))
im = Image.new("RGB", (128, 128), (24, 25, 29)); d = ImageDraw.Draw(im)
d.rounded_rectangle([14, 38, 100, 92], 8, fill=(52, 55, 64)); d.rectangle([84, 52, 118, 78], fill=(40, 42, 49)); d.ellipse([92, 56, 112, 76], fill=(15, 16, 20))
d.ellipse([22, 46, 40, 64], fill=ORANGE); d.ellipse([46, 46, 64, 64], fill=GREEN); d.line([(30, 38), (22, 14)], fill=(130, 132, 140), width=3); d.line([(52, 38), (60, 14)], fill=(130, 132, 140), width=3)
save("icon.png", im)
print("done", len(TILES), "label tiles")
