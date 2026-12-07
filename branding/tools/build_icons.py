#!/usr/bin/env python3
"""TellyBari UI icon generator.

Source of truth: branding/icons/*.svg — 24x24 viewBox, stroke-width 2, round caps and joins, `currentColor`.
Supported elements: <path d>, <circle cx cy r>, <rect x y width height rx>. An element with fill="currentColor"
is filled *and* stroked (so solid shapes get the same rounded corners as outlines).

Outputs:
  core/designsystem/src/main/kotlin/.../icon/TellyIcons.kt   (generated ImageVectors)
  branding/exports/icons-contact-sheet.png                    (visual review at 24 px and 48 px)

Run: python3 branding/tools/build_icons.py
"""
from __future__ import annotations

import io
import os
import re
import xml.etree.ElementTree as ET

import sys

import cairosvg
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from geometry import kt_string  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SRC = os.path.join(ROOT, "branding", "icons")
KT = os.path.join(ROOT, "core", "designsystem", "src", "main", "kotlin", "com", "riyadm", "tellybari", "core",
                  "designsystem", "icon", "TellyIcons.kt")
SHEET = os.path.join(ROOT, "branding", "exports", "icons-contact-sheet.png")
NS = "{http://www.w3.org/2000/svg}"

# Human description per icon, used for KDoc. Keep in sync when adding icons.
DOCS = {
    "home": "Home screen.", "live_tv": "Live TV / watch now.", "tv": "A television; TV mode.",
    "tv_off": "Channel or stream unavailable.", "channel_list": "Channel list.", "playlist": "Playlist / source.",
    "star": "Favourite (on). Pair with a label, never colour alone.", "star_outline": "Favourite (off).",
    "guide": "Program guide (EPG).", "calendar": "Date picker / schedule.", "clock": "Time, reminders at a time.",
    "settings": "Settings.", "search": "Search.", "back": "Back / navigate up.", "play": "Play.", "pause": "Pause.",
    "info": "Channel or program information.", "help": "Help.", "alert": "Error (circle).",
    "audio_track": "Audio track selection.", "volume": "Volume.", "subtitles": "Subtitles / captions.",
    "aspect_ratio": "Aspect ratio / zoom mode.", "fullscreen": "Enter fullscreen.", "sleep_timer": "Sleep timer.",
    "refresh": "Refresh / retry.", "history": "Previous channel / recently watched.",
    "next_channel": "Next channel.", "previous_channel": "Previous channel.", "warning": "Warning.",
    "wifi": "Network connected.", "wifi_off": "No network connection.", "lock": "Locked / parental control.",
    "eye": "Visible / show.", "eye_off": "Hidden channel.", "block": "Blocked channel.", "check": "Selected / done.",
    "chevron_left": "Chevron left.", "chevron_right": "Chevron right; opens a sub-screen.", "chevron_up": "Chevron up.",
    "chevron_down": "Chevron down; expands.", "close": "Close / dismiss.", "plus": "Add / increase.",
    "minus": "Remove / decrease.", "more": "More actions.", "drag_handle": "Reorder handle.",
    "globe": "Country / region.", "language": "Language.", "category": "Category.", "remote": "Remote control settings.",
    "dialpad": "Numeric channel entry.", "accessibility": "Accessibility.", "tune": "Advanced / tuning settings.",
    "filter": "Filter.", "sort": "Sort order.", "download": "Import / restore backup.",
    "upload": "Export / create backup.", "picture_in_picture": "Picture-in-picture.", "delete": "Delete.",
    "edit": "Edit / rename.", "bell": "Program reminder.", "power": "Exit the app.", "link": "Playlist URL / link.",
}


def f(v: float) -> str:
    s = f"{v:.3f}".rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def rect_path(x, y, w, h, rx):
    rx = min(rx, w / 2, h / 2)
    if rx <= 0:
        return f"M{f(x)} {f(y)}H{f(x + w)}V{f(y + h)}H{f(x)}Z"
    return (f"M{f(x + rx)} {f(y)}H{f(x + w - rx)}A{f(rx)} {f(rx)} 0 0 1 {f(x + w)} {f(y + rx)}"
            f"V{f(y + h - rx)}A{f(rx)} {f(rx)} 0 0 1 {f(x + w - rx)} {f(y + h)}H{f(x + rx)}"
            f"A{f(rx)} {f(rx)} 0 0 1 {f(x)} {f(y + h - rx)}V{f(y + rx)}A{f(rx)} {f(rx)} 0 0 1 {f(x + rx)} {f(y)}Z")


def circle_path(cx, cy, r):
    return (f"M{f(cx - r)} {f(cy)}A{f(r)} {f(r)} 0 1 1 {f(cx + r)} {f(cy)}"
            f"A{f(r)} {f(r)} 0 1 1 {f(cx - r)} {f(cy)}Z")


def load(name: str):
    tree = ET.parse(os.path.join(SRC, name + ".svg"))
    root = tree.getroot()
    assert root.get("viewBox") == "0 0 24 24", f"{name}: viewBox must be 0 0 24 24"
    assert root.get("stroke-width") == "2", f"{name}: stroke-width must be 2"
    out = []
    for el in root:
        tag = el.tag.replace(NS, "")
        filled = el.get("fill") == "currentColor"
        if tag == "path":
            d = el.get("d")
        elif tag == "circle":
            d = circle_path(float(el.get("cx")), float(el.get("cy")), float(el.get("r")))
        elif tag == "rect":
            d = rect_path(float(el.get("x")), float(el.get("y")), float(el.get("width")), float(el.get("height")),
                          float(el.get("rx", "0")))
        else:
            raise SystemExit(f"{name}: unsupported element <{tag}>")
        out.append((re.sub(r"\s+", " ", d.strip()), filled))
    return out


def pascal(name: str) -> str:
    return "".join(p.capitalize() for p in name.split("_"))


def write_kotlin(icons):
    lines = [
        "// GENERATED by branding/tools/build_icons.py from branding/icons/*.svg — do not edit by hand.",
        "package com.riyadm.tellybari.core.designsystem.icon",
        "",
        "import androidx.compose.ui.graphics.Color",
        "import androidx.compose.ui.graphics.SolidColor",
        "import androidx.compose.ui.graphics.StrokeCap",
        "import androidx.compose.ui.graphics.StrokeJoin",
        "import androidx.compose.ui.graphics.vector.ImageVector",
        "import androidx.compose.ui.graphics.vector.addPathNodes",
        "import androidx.compose.ui.unit.dp",
        "",
        "/**",
        " * TellyBari's original icon set: 24-unit grid, single 2-unit stroke, round caps and joins.",
        " *",
        " * Icons are monochrome; tint them with `Icon(tint = ...)` (both Material 3 and TV Material `Icon` do this).",
        " * Never use an icon as the only carrier of meaning on TV: pair it with a label or a content description.",
        " * Vectors are built lazily on first use and then cached.",
        " */",
        "object TellyIcons {",
    ]
    for name, paths in icons:
        prop = pascal(name)
        lines.append(f"    /** {DOCS.get(name, name)} */")
        lines.append(f"    val {prop}: ImageVector by lazy {{")
        lines.append(f'        icon(')
        lines.append(f'            "{prop}",')
        for d, filled in paths:
            fn = "F" if filled else "S"
            lines.append(f'            {fn}({kt_string(d, " " * 16)}),')
        lines.append("        )")
        lines.append("    }")
        lines.append("")
    lines.append("    /** Every icon with its name, for galleries, previews and screenshot tests. */")
    lines.append("    internal val all: List<Pair<String, ImageVector>> by lazy {")
    lines.append("        listOf(")
    for name, _ in icons:
        lines.append(f'            "{pascal(name)}" to {pascal(name)},')
    lines.append("        )")
    lines.append("    }")
    lines.append("}")
    lines += [
        "",
        "/** One path of an icon. [filled] paths are filled and stroked so their corners stay rounded. */",
        "private class IconPath(val pathData: String, val filled: Boolean)",
        "",
        "@Suppress(\"FunctionName\")",
        "private fun S(pathData: String) = IconPath(pathData, filled = false)",
        "",
        "@Suppress(\"FunctionName\")",
        "private fun F(pathData: String) = IconPath(pathData, filled = true)",
        "",
        "private val IconInk = SolidColor(Color.Black)",
        "",
        "private fun icon(name: String, vararg paths: IconPath): ImageVector =",
        "    ImageVector.Builder(",
        "        name = \"TellyIcons.$name\",",
        "        defaultWidth = 24.dp,",
        "        defaultHeight = 24.dp,",
        "        viewportWidth = 24f,",
        "        viewportHeight = 24f,",
        "    ).apply {",
        "        for (p in paths) {",
        "            addPath(",
        "                pathData = addPathNodes(p.pathData),",
        "                fill = if (p.filled) IconInk else null,",
        "                stroke = IconInk,",
        "                strokeLineWidth = 2f,",
        "                strokeLineCap = StrokeCap.Round,",
        "                strokeLineJoin = StrokeJoin.Round,",
        "            )",
        "        }",
        "    }.build()",
        "",
    ]
    os.makedirs(os.path.dirname(KT), exist_ok=True)
    with open(KT, "w", encoding="utf-8") as fh:
        fh.write("\n".join(lines))


def svg_for(paths, color="#F2F6F5"):
    els = []
    for d, filled in paths:
        fill = color if filled else "none"
        els.append(f'<path d="{d}" fill="{fill}" stroke="{color}" stroke-width="2" stroke-linecap="round" '
                   f'stroke-linejoin="round"/>')
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">{"".join(els)}</svg>'


def contact_sheet(icons):
    cols = 8
    cw, ch = 150, 132
    rows = (len(icons) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * cw, rows * ch + 10), "#0B0E10")
    d = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype("/usr/share/fonts/google-roboto/Roboto-Regular.ttf", 13)
    except OSError:
        font = ImageFont.load_default()
    for i, (name, paths) in enumerate(icons):
        x, y = (i % cols) * cw, (i // cols) * ch
        svg = svg_for(paths).encode()
        big = Image.open(io.BytesIO(cairosvg.svg2png(bytestring=svg, output_width=48, output_height=48)))
        small = Image.open(io.BytesIO(cairosvg.svg2png(bytestring=svg, output_width=24, output_height=24)))
        teal = Image.open(io.BytesIO(cairosvg.svg2png(bytestring=svg_for(paths, "#19C3A6").encode(),
                                                      output_width=32, output_height=32)))
        d.rounded_rectangle((x + 8, y + 8, x + cw - 8, y + ch - 8), radius=10, fill="#141A1D")
        sheet.paste(big, (x + 22, y + 22), big)
        sheet.paste(teal, (x + 82, y + 22), teal)
        sheet.paste(small, (x + 90, y + 62), small)
        d.text((x + 18, y + 98), name, fill="#A7B4B3", font=font)
    os.makedirs(os.path.dirname(SHEET), exist_ok=True)
    sheet.save(SHEET)


def main():
    names = sorted(n[:-4] for n in os.listdir(SRC) if n.endswith(".svg"))
    missing = [n for n in names if n not in DOCS]
    if missing:
        raise SystemExit(f"add DOCS entries for: {missing}")
    icons = [(n, load(n)) for n in names]
    write_kotlin(icons)
    contact_sheet(icons)
    print(f"{len(icons)} icons -> {os.path.relpath(KT, ROOT)}, {os.path.relpath(SHEET, ROOT)}")


if __name__ == "__main__":
    main()
