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

# ---- desk top panel (128x128, 8 px per block pixel) ----
im = Image.new("RGB", (128, 128), (34, 36, 42)); d = ImageDraw.Draw(im); f = font(7)
d.rectangle([0, 0, 127, 127], outline=(18, 19, 22), width=2)
def btn(x, y, w, h, c=BTN, ol=None):
    d.rectangle([x, y, x + w - 1, y + h - 1], fill=c, outline=ol)
for i in range(9):  # PGM and PVW rows (9th is BLK)
    btn(6 + 13 * i, 24, 11, 14, (70, 52, 36), (140, 82, 30)); btn(6 + 13 * i, 42, 11, 14, (40, 66, 50), (40, 130, 78))
    d.text((8 + 13 * i, 27), str(i + 1) if i < 8 else "B", fill=(235, 235, 240), font=f)
    d.text((8 + 13 * i, 45), str(i + 1) if i < 8 else "B", fill=(235, 235, 240), font=f)
btn(6, 66, 34, 22); btn(44, 66, 34, 22); btn(82, 66, 40, 22, (96, 36, 36))
d.text((14, 72), "CUT", fill=(235, 235, 240), font=f); d.text((50, 72), "AUTO", fill=(235, 235, 240), font=f); d.text((92, 72), "FTB", fill=(235, 235, 240), font=f)
d.ellipse([10, 96, 38, 124], fill=(20, 21, 25), outline=(80, 82, 90)); d.ellipse([18, 104, 30, 116], fill=(90, 92, 100))   # joystick
for i in range(4): d.rectangle([52 + 16 * i, 98, 60 + 16 * i, 122], fill=(20, 21, 25)); d.rectangle([52 + 16 * i, 102 + 5 * i, 60 + 16 * i, 108 + 5 * i], fill=(150, 152, 160))
d.rectangle([116, 94, 120, 124], fill=(20, 21, 25)); d.rectangle([112, 100, 124, 108], fill=(200, 202, 210))  # T-bar
im.save(p("textures/block/desk_panel.png"))

# ---- multiview monitor face (140x90, 10 px per block pixel) ----
im = Image.new("RGB", (140, 90), (14, 15, 19)); d = ImageDraw.Draw(im); f = font(8)
d.rectangle([4, 4, 67, 39], fill=(11, 14, 24), outline=(48, 50, 58)); d.rectangle([72, 4, 135, 39], fill=(11, 14, 24), outline=(48, 50, 58))
d.text((8, 28), "PVW", fill=GREEN, font=f); d.text((76, 28), "PGM", fill=ORANGE, font=f)
for i in range(8):
    x = 3 + 17 * i; d.rectangle([x, 48, x + 14, 59], fill=(11, 14, 24), outline=(48, 50, 58)); d.text((x + 2, 66), f"CAM{i+1}", fill=(150, 154, 166), font=font(6))
im.save(p("textures/block/desk_screen.png"))
im = Image.new("RGB", (16, 16), BODY); d = ImageDraw.Draw(im); d.rectangle([0, 0, 15, 1], fill=DARKB); im.save(p("textures/block/desk_body.png"))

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
def cam_model(tally):
    els = [el([7, 0, 7], [9, 10, 9], "#c"),                                  # tripod column
           el([3, 0, 7], [13, 1, 9], "#c"), el([7, 0, 3], [9, 1, 13], "#c"),  # feet
           el([4, 9, 4], [12, 15, 13], "#c"),                                 # body
           el([6, 10, 0], [10, 14, 4], "#c"),                                 # lens
           el([5, 15, 8], [11, 16, 12], "#c"),                                # transmitter
           el([5, 16, 11], [6, 22, 12], "#c"), el([10, 16, 11], [11, 22, 12], "#c"),  # antennas
           el([6, 15, 4], [10, 16, 6], "#lamp"),                              # tally lamp, front top
           el([6, 11, 13], [10, 14, 13.4], "#lamp"),                          # tally lamp, back
           el([9.5, 16, 8], [10.5, 17, 9], "#lamp")]                          # transmitter lamp
    return {"parent": "minecraft:block/block", "textures": {"c": "directorsystem:block/camera", "lamp": f"directorsystem:block/lamp_{tally}", "particle": "directorsystem:block/camera"}, "elements": els}
for t in ("off", "pvw", "pgm"):
    json.dump(cam_model(t), open(p(f"models/block/camera_{t}.json"), "w"), indent=1)
state = {"variants": {}}
for i, fc in enumerate(("north", "east", "south", "west")):
    for t in ("off", "pvw", "pgm"):
        state["variants"][f"facing={fc},tally={t}"] = {"model": f"directorsystem:block/camera_{t}", "y": i * 90}
json.dump(state, open(p("blockstates/camera.json"), "w"), indent=1)
desk = {"parent": "minecraft:block/block", "textures": {"b": "directorsystem:block/desk_body", "p": "directorsystem:block/desk_panel", "s": "directorsystem:block/desk_screen", "particle": "directorsystem:block/desk_body"},
        "elements": [
            {"from": [0, 8, 0], "to": [16, 10, 16], "faces": {"up": {"texture": "#p", "uv": [0, 0, 16, 16]}, "down": {"texture": "#b"}, "north": {"texture": "#b"}, "south": {"texture": "#b"}, "east": {"texture": "#b"}, "west": {"texture": "#b"}}},
            el([0, 0, 0], [2, 8, 2], "#b"), el([14, 0, 0], [16, 8, 2], "#b"), el([0, 0, 14], [2, 8, 16], "#b"), el([14, 0, 14], [16, 8, 16], "#b"),
            el([6, 10, 1], [10, 15, 3], "#b"),   # monitor stand
            {"from": [1, 12, 1], "to": [15, 21, 3], "faces": {"south": {"texture": "#s", "uv": [0, 0, 16, 16]}, "north": {"texture": "#b"}, "east": {"texture": "#b"}, "west": {"texture": "#b"}, "up": {"texture": "#b"}, "down": {"texture": "#b"}}}]}
json.dump(desk, open(p("models/block/director_desk.json"), "w"), indent=1)
json.dump({"variants": {f"facing={fc}": {"model": "directorsystem:block/director_desk", "y": ((i + 2) % 4) * 90} for i, fc in enumerate(("north", "east", "south", "west"))}}, open(p("blockstates/director_desk.json"), "w"), indent=1)
json.dump({"parent": "directorsystem:block/camera_off"}, open(p("models/item/camera.json"), "w"))
json.dump({"parent": "directorsystem:block/director_desk"}, open(p("models/item/director_desk.json"), "w"))
json.dump({"parent": "minecraft:item/handheld", "textures": {"layer0": "directorsystem:item/pairing_remote"}}, open(p("models/item/pairing_remote.json"), "w"))

# ---- mod icon ----
im = Image.new("RGB", (128, 128), (24, 25, 29)); d = ImageDraw.Draw(im)
d.rounded_rectangle([14, 38, 100, 92], 8, fill=(52, 55, 64)); d.rectangle([84, 52, 118, 78], fill=(40, 42, 49)); d.ellipse([92, 56, 112, 76], fill=(15, 16, 20))
d.ellipse([22, 46, 40, 64], fill=ORANGE); d.ellipse([46, 46, 64, 64], fill=GREEN); d.line([(30, 38), (22, 14)], fill=(130, 132, 140), width=3); d.line([(52, 38), (60, 14)], fill=(130, 132, 140), width=3)
im.save(p("icon.png"))
print("done")
