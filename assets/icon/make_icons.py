#!/usr/bin/env python3
"""Draws every icon from goose.svg: the launcher's set, and the two pictures the mod uses. Needs Pillow.

    python3 assets/icon/make_icons.py

The launcher's interface has the same paths in launcher/src/ui/Goose.svelte.
"""
import math
import re
from pathlib import Path

from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
LAUNCHER = ROOT / "launcher/src-tauri/icons"
TEXTURES = ROOT / "mod/src/main/resources/assets/gooseify/textures"
BLUE, GRAPHITE, WHITE = "#6cb4ff", "#19191b", "#ffffff"

Point = tuple[float, float]


def arc(start: Point, r: float, large: bool, sweep: bool, end: Point) -> list[Point]:
    """Points along a circle's arc, found the way the SVG specification describes."""
    dx, dy = (start[0] - end[0]) / 2, (start[1] - end[1]) / 2
    half = math.hypot(dx, dy)
    r = max(r, half)
    k = math.sqrt(max(0, r * r - half * half)) / half * (-1 if large == sweep else 1)
    cx, cy = k * dy + (start[0] + end[0]) / 2, -k * dx + (start[1] + end[1]) / 2
    a, b = (math.atan2(p[1] - cy, p[0] - cx) for p in (start, end))
    if sweep and b < a:
        b += math.tau
    if not sweep and b > a:
        b -= math.tau
    return [(cx + r * math.cos(a + (b - a) * i / 48), cy + r * math.sin(a + (b - a) * i / 48)) for i in range(1, 49)]


def lines(path: str) -> list[list[Point]]:
    """The path as polylines. Knows the commands goose.svg uses: M L H v h C a Z."""
    tokens = re.findall(r"[A-Za-z]|-?\d*\.?\d+", path)
    out: list[list[Point]] = []
    at, i, command = (0.0, 0.0), 0, ""

    def take(n: int) -> list[float]:
        nonlocal i
        i += n
        return [float(t) for t in tokens[i - n:i]]

    while i < len(tokens):
        if tokens[i].isalpha():
            command = tokens[i]
            i += 1
        if command == "M":
            x, y = take(2)
            out.append([(x, y)])
        elif command == "L":
            x, y = take(2)
            out[-1].append((x, y))
        elif command == "H":
            out[-1].append((take(1)[0], at[1]))
        elif command == "h":
            out[-1].append((at[0] + take(1)[0], at[1]))
        elif command == "v":
            out[-1].append((at[0], at[1] + take(1)[0]))
        elif command == "C":
            p = [at, *zip(*[iter(take(6))] * 2)]
            for s in range(1, 49):
                t = s / 48
                w = ((1 - t) ** 3, 3 * t * (1 - t) ** 2, 3 * t * t * (1 - t), t**3)
                out[-1].append(tuple(sum(a * q[axis] for a, q in zip(w, p)) for axis in (0, 1)))
        elif command == "a":
            r, _, _, large, sweep, x, y = take(7)
            out[-1] += arc(at, r, bool(large), bool(sweep), (at[0] + x, at[1] + y))
        elif command == "Z":
            out[-1].append(out[-1][0])
        else:
            raise ValueError(f"goose.svg uses {command!r}, which this script doesn't draw")
        at = out[-1][-1]
    return out


GOOSE = [line for d in re.findall(r' d="([^"]+)"', (HERE / "goose.svg").read_text()) for line in lines(d)]


def goose(size: int, colour: str, scale: float, stroke: float, background: str | None = None) -> Image.Image:
    k = 8 if size <= 256 else 4  # drawn large, then scaled down
    n = size * k
    xs, ys = zip(*(p for line in GOOSE for p in line))
    unit = n * scale / 24
    ox, oy = n / 2 - unit * (min(xs) + max(xs)) / 2, n / 2 - unit * (min(ys) + max(ys)) / 2
    mask = Image.new("L", (n, n))
    pen = ImageDraw.Draw(mask)
    width = unit * stroke
    for line in GOOSE:
        points = [(ox + x * unit, oy + y * unit) for x, y in line]
        pen.line(points, fill=255, width=round(width))
        for x, y in points:
            pen.ellipse((x - width / 2, y - width / 2, x + width / 2, y + width / 2), fill=255)
    image = Image.new("RGBA", (n, n), (*Image.new("RGB", (1, 1), colour).getpixel((0, 0)), 0))
    if background:
        ImageDraw.Draw(image).rounded_rectangle((0, 0, n - 1, n - 1), radius=n * 0.22, fill=background)
        image.paste(colour, mask=mask)
    else:
        image.putalpha(mask)
    return image.resize((size, size), Image.LANCZOS)


def tile(size: int) -> Image.Image:
    """The app icon. Small ones get a larger, heavier goose so it stays readable."""
    small = size <= 24
    return goose(size, BLUE, 0.84 if small else 0.7, 2.3 if small else 1.9, GRAPHITE)


def padded(size: int) -> Image.Image:
    """macOS icons leave a margin around the rounded square."""
    canvas = Image.new("RGBA", (size, size))
    inner = round(size * 824 / 1024)
    canvas.paste(tile(inner), ((size - inner) // 2,) * 2)
    return canvas


if __name__ == "__main__":
    for name, size in {"32x32.png": 32, "128x128.png": 128, "128x128@2x.png": 256, "icon.png": 512}.items():
        tile(size).save(LAUNCHER / name)
    sizes = [16, 24, 32, 48, 64, 256]
    images = [tile(s) for s in sizes]
    images[-1].save(LAUNCHER / "icon.ico", sizes=[(s, s) for s in sizes], append_images=images[:-1])
    padded(1024).save(LAUNCHER / "icon.icns", append_images=[padded(s) for s in (16, 32, 64, 128, 256, 512)])
    tile(256).save(TEXTURES / "mark.png", optimize=True)
    goose(1024, WHITE, 1, 1.6).save(TEXTURES / "goose.png", optimize=True)
