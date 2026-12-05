"""Draws the iPhone app icon from the Android launcher's own vectors, so the two phones show one icon.

    .venv/bin/python tools/ios/icon.py

Reads app/src/main/res/drawable/ic_launcher_background.xml and ic_launcher_foreground.xml (108 x 108 viewport) and
writes iosApp/DrillCalc/Assets.xcassets/AppIcon.appiconset/AppIcon.png: 1024 x 1024, opaque (iOS rejects an icon
with alpha) and square (iOS rounds the corners itself).

An Android launcher shows the central 72 of the 108 units through its mask, so that window becomes the whole iOS icon.
Draws what these two files use: linear gradient fills, solid fills, stroked paths with round caps, and the path
commands M L H V A C Z in both cases.
"""
import json
import math
import re
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app/src/main/res/drawable"
OUT = ROOT / "iosApp/DrillCalc/Assets.xcassets/AppIcon.appiconset"
ANDROID = "{http://schemas.android.com/apk/res/android}"
AAPT = "{http://schemas.android.com/aapt}"

SIZE = 1024
SUPER = 3                      # drawn at 3x and shrunk, for smooth edges
WINDOW_FROM, WINDOW_TO = 18.0, 90.0   # the part of the 108 viewport an Android launcher shows


def colour(text):
    """#AARRGGBB (or #RRGGBB) as (r, g, b, a)."""
    h = text.lstrip("#")
    if len(h) == 6:
        h = "FF" + h
    a, r, g, b = (int(h[i:i + 2], 16) for i in (0, 2, 4, 6))
    return r, g, b, a


def flatten_arc(p0, rx, ry, rot, large, sweep, p1, steps=24):
    """Points along an SVG arc from p0 to p1 (the standard endpoint to centre conversion)."""
    (x1, y1), (x2, y2) = p0, p1
    if rx == 0 or ry == 0 or p0 == p1:
        return [p1]
    phi = math.radians(rot)
    c, s = math.cos(phi), math.sin(phi)
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    x1p, y1p = c * dx + s * dy, -s * dx + c * dy
    rx, ry = abs(rx), abs(ry)
    lam = x1p ** 2 / rx ** 2 + y1p ** 2 / ry ** 2
    if lam > 1:
        rx, ry = rx * math.sqrt(lam), ry * math.sqrt(lam)
    num = rx ** 2 * ry ** 2 - rx ** 2 * y1p ** 2 - ry ** 2 * x1p ** 2
    den = rx ** 2 * y1p ** 2 + ry ** 2 * x1p ** 2
    k = math.sqrt(max(0.0, num / den)) * (-1 if large == sweep else 1)
    cxp, cyp = k * rx * y1p / ry, -k * ry * x1p / rx
    cx, cy = c * cxp - s * cyp + (x1 + x2) / 2, s * cxp + c * cyp + (y1 + y2) / 2

    def angle(ux, uy, vx, vy):
        a = math.atan2(ux * vy - uy * vx, ux * vx + uy * vy)
        return a

    t1 = angle(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry)
    dt = angle((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
    if not sweep and dt > 0:
        dt -= 2 * math.pi
    elif sweep and dt < 0:
        dt += 2 * math.pi
    out = []
    for i in range(1, steps + 1):
        t = t1 + dt * i / steps
        x, y = rx * math.cos(t), ry * math.sin(t)
        out.append((c * x - s * y + cx, s * x + c * y + cy))
    return out


def parse_path(d):
    """Subpaths of a path's data: a list of (points, closed)."""
    tokens = re.findall(r"[MmLlHhVvAaCcZz]|-?\d*\.?\d+(?:e-?\d+)?", d)
    subpaths, pts, closed = [], [], False
    pos = start = (0.0, 0.0)
    i, cmd = 0, None

    def num():
        nonlocal i
        v = float(tokens[i])
        i += 1
        return v

    def flush():
        nonlocal pts, closed
        if pts:
            subpaths.append((pts, closed))
        pts, closed = [], False

    while i < len(tokens):
        if re.match(r"[A-Za-z]", tokens[i]):
            cmd = tokens[i]
            i += 1
            if cmd in "Zz":
                closed = True
                flush()
                pos = start
                continue
        rel = cmd.islower()
        c = cmd.upper()
        ox, oy = pos if rel else (0.0, 0.0)
        if c == "M":
            flush()
            pos = start = (ox + num(), oy + num())
            pts = [pos]
            cmd = "l" if rel else "L"       # more pairs after a move are lines
        elif c == "L":
            pos = (ox + num(), oy + num())
            pts.append(pos)
        elif c == "H":
            pos = (ox + num(), pos[1])
            pts.append(pos)
        elif c == "V":
            pos = (pos[0], oy + num())
            pts.append(pos)
        elif c == "A":
            rx, ry, rot, large, sweep = num(), num(), num(), int(num()), int(num())
            end = (ox + num(), oy + num())
            pts.extend(flatten_arc(pos, rx, ry, rot, large, sweep, end))
            pos = end
        elif c == "C":
            p0 = pos
            c1 = (ox + num(), oy + num())
            c2 = (ox + num(), oy + num())
            end = (ox + num(), oy + num())
            for n in range(1, 25):
                t = n / 24
                u = 1 - t
                pts.append(tuple(u ** 3 * p0[k] + 3 * u * u * t * c1[k] + 3 * u * t * t * c2[k] + t ** 3 * end[k] for k in (0, 1)))
            pos = end
        else:
            raise ValueError(f"path command {cmd} is not supported")
    flush()
    return subpaths


def to_pixels(p):
    """A point of the 108 viewport as a pixel of the supersampled icon."""
    scale = SIZE * SUPER / (WINDOW_TO - WINDOW_FROM)
    return ((p[0] - WINDOW_FROM) * scale, (p[1] - WINDOW_FROM) * scale)


def gradient_layer(node):
    """The background's linear gradient, at SIZE (a gradient is smooth, so it needs no supersampling)."""
    g = node.find(f"{AAPT}attr/gradient")
    x0, y0, x1, y1 = (float(g.get(ANDROID + k)) for k in ("startX", "startY", "endX", "endY"))
    stops = sorted((float(i.get(ANDROID + "offset")), colour(i.get(ANDROID + "color"))) for i in g.findall("item"))
    dx, dy = x1 - x0, y1 - y0
    span = dx * dx + dy * dy
    img = Image.new("RGBA", (SIZE, SIZE))
    step = (WINDOW_TO - WINDOW_FROM) / SIZE
    px = []
    for row in range(SIZE):
        y = WINDOW_FROM + (row + 0.5) * step
        for col in range(SIZE):
            x = WINDOW_FROM + (col + 0.5) * step
            t = min(1.0, max(0.0, ((x - x0) * dx + (y - y0) * dy) / span))
            for (o0, c0), (o1, c1) in zip(stops, stops[1:]):
                if t <= o1:
                    f = (t - o0) / (o1 - o0) if o1 > o0 else 0.0
                    px.append(tuple(round(a + (b - a) * f) for a, b in zip(c0, c1)))
                    break
    img.putdata(px)
    return img


def vector_layer(path):
    """A vector drawable's paths drawn over a transparent SIZE x SIZE canvas."""
    canvas = Image.new("RGBA", (SIZE * SUPER, SIZE * SUPER), (0, 0, 0, 0))
    for node in ET.parse(path).getroot().iter("path"):
        data = node.get(ANDROID + "pathData")
        fill, stroke = node.get(ANDROID + "fillColor"), node.get(ANDROID + "strokeColor")
        layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
        draw = ImageDraw.Draw(layer)
        for pts, _closed in parse_path(data):
            px = [to_pixels(p) for p in pts]
            if fill and colour(fill)[3]:
                draw.polygon(px, fill=colour(fill))
            if stroke:
                width = float(node.get(ANDROID + "strokeWidth", "1")) * SIZE * SUPER / (WINDOW_TO - WINDOW_FROM)
                ink = colour(stroke)
                draw.line(px, fill=ink, width=round(width))
                for x, y in px:       # round caps and joins
                    draw.ellipse([x - width / 2, y - width / 2, x + width / 2, y + width / 2], fill=ink)
        canvas = Image.alpha_composite(canvas, layer)
    return canvas.resize((SIZE, SIZE), Image.LANCZOS)


def main():
    background = gradient_layer(ET.parse(RES / "ic_launcher_background.xml").getroot().find("path"))
    icon = Image.alpha_composite(background, vector_layer(RES / "ic_launcher_foreground.xml")).convert("RGB")
    OUT.mkdir(parents=True, exist_ok=True)
    icon.save(OUT / "AppIcon.png")
    # One 1024 universal image: Xcode 14 and later cut every size from it.
    (OUT / "Contents.json").write_text(json.dumps({
        "images": [{"filename": "AppIcon.png", "idiom": "universal", "platform": "ios", "size": "1024x1024"}],
        "info": {"author": "xcode", "version": 1},
    }, indent=2) + "\n")
    (OUT.parent / "Contents.json").write_text(json.dumps({"info": {"author": "xcode", "version": 1}}, indent=2) + "\n")
    print(f"wrote {OUT / 'AppIcon.png'}")


if __name__ == "__main__":
    main()
