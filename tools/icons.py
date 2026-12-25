#!/usr/bin/env python3
"""Builds the in-game icon font and its names (mod/src/main/java/dev/gooseify/client/gfx/Icons.java).

    npm pack lucide-static@0.468.0 && tar xzf lucide-static-0.468.0.tgz
    python3 tools/icons.py package/font

Lucide (https://lucide.dev, ISC) cut down to the icons listed here. Add a name and rerun to use another.
"""
import re
import sys
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parents[1]
NAMES = """
activity align-center align-left align-right anchor archive arrow-down arrow-left arrow-right arrow-up at-sign award axe
bed bell bird blend blocks bot box bug
calendar camera chart-line chart-no-axes-column check chevron-down chevron-left chevron-right chevron-up circle circle-check
circle-dot circle-help circle-x clapperboard clipboard clock cloud cloud-rain cloud-sun compass contrast copy cpu crosshair crown
diamond download droplet droplets
earth ellipsis external-link eye eye-off
fast-forward file-text flag flame flask-conical focus folder frame
gauge gamepad-2 gem gift globe grip grip-vertical
hand hash heart heart-pulse history hourglass house
image info
key-round keyboard
layers layout-dashboard layout-grid layout-list layout-template lightbulb list list-checks loader lock log-out
magnet map map-pin maximize medal megaphone menu message-square minus monitor moon mouse mouse-pointer-2 move move-diagonal-2 music
navigation network
package paintbrush palette panels-top-left pause pencil person-standing pickaxe pin pipette play plug plus power
radar redo-2 refresh-cw repeat rewind rotate-3d rotate-ccw route ruler
save scaling scan scan-eye scan-search scissors scroll-text search send server settings shield shield-alert shield-check shirt skull
skip-back skip-forward sliders-horizontal smile snowflake sparkles square square-dashed star step-back step-forward stretch-horizontal sun sunrise sword swords
table-2 tag target text-cursor-input thermometer timer toggle-right trash-2 trending-up triangle-alert trophy type
undo-2 upload user user-plus users
video volume-2 volume-x
wand-sparkles waves wifi wind
x
zap zoom-in
""".split()


def main(font_dir: Path) -> None:
    css = (font_dir / "lucide.css").read_text()
    codes = {m[1]: int(m[2], 16) for m in re.finditer(r'\.icon-([a-z0-9-]+)::?before\s*\{\s*content:\s*"\\([0-9a-f]+)"', css)}
    missing = [n for n in NAMES if n not in codes]
    if missing:
        sys.exit(f"Not in this Lucide version: {', '.join(missing)}")
    font = TTFont(font_dir / "lucide.ttf")
    options = subset.Options(notdef_outline=True, hinting=False, layout_features=[], glyph_names=False)
    cutter = subset.Subsetter(options)
    cutter.populate(unicodes=[codes[n] for n in NAMES])
    cutter.subset(font)
    out = ROOT / "mod/src/main/resources/assets/gooseify/fonts/lucide.ttf"
    out.parent.mkdir(parents=True, exist_ok=True)
    font.save(out)
    lines = [f'    public static final char {n.upper().replace("-", "_")} = \'\\u{codes[n]:04x}\';' for n in NAMES]
    java = ROOT / "mod/src/main/java/dev/gooseify/client/gfx/Icons.java"
    java.parent.mkdir(parents=True, exist_ok=True)
    java.write_text(
        "package dev.gooseify.client.gfx;\n\n"
        "/** Lucide icons (ISC). Made by tools/icons.py: add a name there and rerun it, don't edit this file. */\n"
        "public final class Icons {\n    private Icons() {\n    }\n\n" + "\n".join(lines) + "\n}\n")
    print(f"{len(NAMES)} icons, {out.stat().st_size} bytes")


main(Path(sys.argv[1]))
