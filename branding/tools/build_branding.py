#!/usr/bin/env python3
"""TellyBari branding generator.

One geometry source -> every brand asset:
  branding/logo/*.svg                      editable masters (mark, mono mark, app icon, wordmark, lockups)
  branding/exports/*.png                   rendered PNGs (store icon, social preview, banner, previews)
  app/src/main/res/drawable/*.xml          adaptive icon layers, monochrome layer, splash mark
  app/src/main/res/drawable-xhdpi/tv_banner.png
  core/designsystem/.../brand/TellyBrandPaths.kt   path data for the Compose logo/wordmark

Run from anywhere:  python3 branding/tools/build_branding.py
Requires: python3, cairosvg, Pillow, fontTools, uharfbuzz, and the Montserrat SemiBold font (SIL OFL 1.1).
"""
from __future__ import annotations

import io
import math
import os
import sys

import cairosvg
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from geometry import Xf, fmt, kt_string, play_triangle, rounded_polygon, rounded_rect, text_glyphs  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
LOGO = os.path.join(ROOT, "branding", "logo")
EXPORTS = os.path.join(ROOT, "branding", "exports")
RES = os.path.join(ROOT, "app", "src", "main", "res")
KT_BRAND = os.path.join(ROOT, "core", "designsystem", "src", "main", "kotlin", "com", "riyadm", "tellybari",
                        "core", "designsystem", "brand", "TellyBrandPaths.kt")

WORDMARK_FONT = "/usr/share/fonts/julietaula-montserrat-fonts/Montserrat-SemiBold.otf"
TAGLINE_FONT = "/usr/share/fonts/julietaula-montserrat-fonts/Montserrat-Medium.otf"

# Brand palette. Mirrors core/designsystem/.../theme/Tokens.kt (Palette) — keep in sync.
C = dict(
    ink950="#07090A", ink900="#0B0E10", ink850="#101417", ink800="#141A1D", ink750="#1A2125",
    fog50="#F2F6F5", fog300="#A7B4B3",
    teal200="#7EEBD6", teal300="#4FE0C4", teal400="#19C3A6", teal500="#10A88F", teal600="#0E8F7A",
)
MARK_GRAD = (C["teal300"], C["teal500"])  # top-left -> bottom-right
SCREEN_GRAD = ("#121A1E", C["ink950"])  # top -> bottom

# ---------------------------------------------------------------------------------------------------------------
# The mark, in a 100-unit design box. House silhouette = TV bezel; 16:9 screen; play symbol.
# ---------------------------------------------------------------------------------------------------------------
HOUSE_PTS = [(50, 10), (89, 36), (89, 84), (11, 84), (11, 36)]
HOUSE_R = [7, 7, 13, 13, 7]
SCREEN = (21, 40, 58, 33, 7)  # x, y, w, h, r  (58:33 ~ 16:9)
PLAY = (51.6, 56.5, 19.5, 2.6)  # centroid x, y, height, corner radius
MARK_BOX = (11, 10, 89, 84)  # bounding box of the mark in design units
MARK_W, MARK_H = MARK_BOX[2] - MARK_BOX[0], MARK_BOX[3] - MARK_BOX[1]


def mark_paths(xf: Xf):
    house = rounded_polygon(HOUSE_PTS, HOUSE_R, xf)
    screen = rounded_rect(*SCREEN, xf=xf)
    play = play_triangle(*PLAY, xf=xf)
    return house, screen, play


def grad_pts(xf: Xf):
    (x0, y0), (x1, y1) = xf.p(MARK_BOX[0], MARK_BOX[1]), xf.p(MARK_BOX[2], MARK_BOX[3])
    (sx0, sy0), (sx1, sy1) = xf.p(SCREEN[0], SCREEN[1]), xf.p(SCREEN[0], SCREEN[1] + SCREEN[3])
    return (x0, y0, x1, y1), (sx0, sy0, sx1, sy1)


def svg_mark(xf: Xf, uid: str, mono: str | None = None) -> str:
    """SVG elements for the mark. mono=<color> draws a single-colour version with the screen as a hole."""
    house, screen, play = mark_paths(xf)
    if mono:
        return (f'<path fill="{mono}" fill-rule="evenodd" d="{house} {screen}"/>'
                f'<path fill="{mono}" d="{play}"/>')
    (x0, y0, x1, y1), (sx0, sy0, sx1, sy1) = grad_pts(xf)
    return (
        f'<defs><linearGradient id="{uid}-b" gradientUnits="userSpaceOnUse" x1="{fmt(x0)}" y1="{fmt(y0)}" '
        f'x2="{fmt(x1)}" y2="{fmt(y1)}"><stop offset="0" stop-color="{MARK_GRAD[0]}"/>'
        f'<stop offset="1" stop-color="{MARK_GRAD[1]}"/></linearGradient>'
        f'<linearGradient id="{uid}-s" gradientUnits="userSpaceOnUse" x1="{fmt(sx0)}" y1="{fmt(sy0)}" '
        f'x2="{fmt(sx1)}" y2="{fmt(sy1)}"><stop offset="0" stop-color="{SCREEN_GRAD[0]}"/>'
        f'<stop offset="1" stop-color="{SCREEN_GRAD[1]}"/></linearGradient></defs>'
        f'<path fill="url(#{uid}-b)" fill-rule="evenodd" d="{house} {screen}"/>'
        f'<path fill="url(#{uid}-s)" d="{screen}"/>'
        f'<path fill="{C["fog50"]}" d="{play}"/>'
    )


def svg_background(w: float, h: float, uid: str, glow_cx: float, glow_cy: float, glow_r: float,
                   glow_alpha: float = 0.16) -> str:
    return (
        f'<defs><linearGradient id="{uid}-bg" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="0" y2="{fmt(h)}">'
        f'<stop offset="0" stop-color="{C["ink800"]}"/><stop offset="1" stop-color="{C["ink950"]}"/></linearGradient>'
        f'<radialGradient id="{uid}-gl" gradientUnits="userSpaceOnUse" cx="{fmt(glow_cx)}" cy="{fmt(glow_cy)}" '
        f'r="{fmt(glow_r)}"><stop offset="0" stop-color="{C["teal400"]}" stop-opacity="{glow_alpha}"/>'
        f'<stop offset="1" stop-color="{C["teal400"]}" stop-opacity="0"/></radialGradient></defs>'
        f'<rect width="{fmt(w)}" height="{fmt(h)}" fill="url(#{uid}-bg)"/>'
        f'<rect width="{fmt(w)}" height="{fmt(h)}" fill="url(#{uid}-gl)"/>'
    )


def svg_doc(w, h, body, vw=None, vh=None) -> str:
    vw, vh = vw or w, vh or h
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{fmt(w)}" height="{fmt(h)}" '
            f'viewBox="0 0 {fmt(vw)} {fmt(vh)}">{body}</svg>\n')


# ---------------------------------------------------------------------------------------------------------------
# Wordmark: Montserrat SemiBold outlines, tightened, with the dot of the "i" replaced by a small play triangle.
# ---------------------------------------------------------------------------------------------------------------
WORD = "TellyBari"
WORD_TRACKING = -0.012


def wordmark(size: float, x: float, baseline: float):
    """Returns (letters_path, dot_path, width, cap_height, bounds(x0,y0,x1,y1))."""
    glyphs, adv, m = text_glyphs(WORDMARK_FONT, WORD, size, x, baseline, WORD_TRACKING)
    letters, dot = [], ""
    bx0, by0, bx1, by1 = 1e9, 1e9, -1e9, -1e9
    for ch, contours in glyphs:
        if ch == "i":
            # the dot is the contour whose top is highest (smallest y)
            top = min(contours, key=lambda c: c[1][1])
            for c in contours:
                if c is not top:
                    letters.append(c[0])
                    bx0, by0, bx1, by1 = min(bx0, c[1][0]), min(by0, c[1][1]), max(bx1, c[1][2]), max(by1, c[1][3])
            stem = next(c for c in contours if c is not top)[1]
            x0, y0, x1, y1 = top[1]
            stem_cx = (stem[0] + stem[2]) / 2
            cy = (y0 + y1) / 2
            h = (y1 - y0) * 1.28
            w = h * math.sqrt(3) / 2
            # centre the triangle's bounding box on the stem, nudged right a hair for optical balance
            cx = stem_cx - w / 6 + w * 0.05
            dot = play_triangle(cx, cy, h, h * 0.14)
            by0 = min(by0, cy - h / 2)
            bx1 = max(bx1, cx + 2 * w / 3)
        else:
            for p, b in contours:
                letters.append(p)
                bx0, by0, bx1, by1 = min(bx0, b[0]), min(by0, b[1]), max(bx1, b[2]), max(by1, b[3])
    return " ".join(letters), dot, adv, m["cap"], (bx0, by0, bx1, by1)


def text_outline(font, text, size, x, baseline, tracking=0.0):
    glyphs, adv, m = text_glyphs(font, text, size, x, baseline, tracking)
    return " ".join(p for _, cs in glyphs for p, _ in cs), adv, m


# ---------------------------------------------------------------------------------------------------------------
# Android vector drawable writers
# ---------------------------------------------------------------------------------------------------------------
AAPT = 'xmlns:aapt="http://schemas.android.com/aapt"'


def argb(hex_rgb: str, alpha: float = 1.0) -> str:
    return f"#{round(alpha * 255):02X}{hex_rgb.lstrip('#').upper()}"


def vd_linear(path: str, x0, y0, x1, y1, c0, c1, even_odd=False) -> str:
    fr = ' android:fillType="evenOdd"' if even_odd else ""
    return (f'    <path android:pathData="{path}"{fr}>\n'
            f'        <aapt:attr name="android:fillColor">\n'
            f'            <gradient android:type="linear" android:startX="{fmt(x0)}" android:startY="{fmt(y0)}"\n'
            f'                android:endX="{fmt(x1)}" android:endY="{fmt(y1)}"\n'
            f'                android:startColor="{argb(c0)}" android:endColor="{argb(c1)}" />\n'
            f'        </aapt:attr>\n'
            f'    </path>\n')


def vd_solid(path: str, color: str, even_odd=False) -> str:
    fr = ' android:fillType="evenOdd"' if even_odd else ""
    return f'    <path android:fillColor="{color}"{fr}\n        android:pathData="{path}" />\n'


def vd_doc(comment: str, body: str, size_dp=108, viewport=108) -> str:
    return (f'<?xml version="1.0" encoding="utf-8"?>\n<!-- {comment}\n     GENERATED by branding/tools/build_branding.py'
            f' — edit the generator, not this file. -->\n'
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android" {AAPT}\n'
            f'    android:width="{size_dp}dp" android:height="{size_dp}dp"\n'
            f'    android:viewportWidth="{viewport}" android:viewportHeight="{viewport}">\n{body}</vector>\n')


def vd_mark(xf: Xf) -> str:
    house, screen, play = mark_paths(xf)
    (x0, y0, x1, y1), (sx0, sy0, sx1, sy1) = grad_pts(xf)
    return (vd_linear(f"{house} {screen}", x0, y0, x1, y1, *MARK_GRAD, even_odd=True)
            + vd_linear(screen, sx0, sy0, sx1, sy1, *SCREEN_GRAD)
            + vd_solid(play, argb(C["fog50"])))


def mark_xf_for_canvas(canvas: float, radius_units: float) -> Xf:
    """Centre the mark in a square canvas so its farthest point sits `radius_units` from the canvas centre."""
    s = radius_units / MARK_MAX_RADIUS
    cx, cy = (MARK_BOX[0] + MARK_BOX[2]) / 2, (MARK_BOX[1] + MARK_BOX[3]) / 2
    return Xf(s, canvas / 2 - cx * s, canvas / 2 - cy * s)


def measure_mark_radius() -> float:
    """Farthest painted point of the mark from its bbox centre, measured on a 2000px raster (design units)."""
    scale = 20
    house, _, _ = mark_paths(Xf(scale))
    png = cairosvg.svg2png(bytestring=svg_doc(2000, 2000, f'<path fill="#000" d="{house}"/>').encode())
    im = Image.open(io.BytesIO(png)).getchannel("A")
    cx, cy = (MARK_BOX[0] + MARK_BOX[2]) / 2 * scale, (MARK_BOX[1] + MARK_BOX[3]) / 2 * scale
    w, h = im.size
    px = im.load()
    best = 0.0
    for y in range(0, h, 2):
        for x in range(0, w, 2):
            if px[x, y] > 127:
                best = max(best, math.hypot(x - cx, y - cy))
    return best / scale


MARK_MAX_RADIUS = 0.0  # set in main()


# ---------------------------------------------------------------------------------------------------------------
# Raster helpers
# ---------------------------------------------------------------------------------------------------------------

def render(svg: str, path: str, w: int, h: int):
    cairosvg.svg2png(bytestring=svg.encode(), write_to=path, output_width=w, output_height=h)


def write(path: str, text: str):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write(text)


def main():
    global MARK_MAX_RADIUS
    MARK_MAX_RADIUS = measure_mark_radius()
    os.makedirs(LOGO, exist_ok=True)
    os.makedirs(EXPORTS, exist_ok=True)

    # ---- Masters: mark -----------------------------------------------------------------------------------------
    pad = 4
    local = Xf(1, -MARK_BOX[0] + pad, -MARK_BOX[1] + pad)
    mw, mh = MARK_W + 2 * pad, MARK_H + 2 * pad
    write(f"{LOGO}/tellybari-mark.svg", svg_doc(mw * 4, mh * 4, svg_mark(local, "m"), mw, mh))
    write(f"{LOGO}/tellybari-mark-mono.svg", svg_doc(mw * 4, mh * 4, svg_mark(local, "m", mono="#000000"), mw, mh))

    # App icon master (full square, adaptive-safe composition at 108 units)
    fg_xf = mark_xf_for_canvas(108, 31.5)
    icon_body = svg_background(108, 108, "i", 54, 50, 50) + svg_mark(fg_xf, "i")
    write(f"{LOGO}/tellybari-app-icon.svg", svg_doc(432, 432, icon_body, 108, 108))

    # ---- Masters: wordmark + lockups ---------------------------------------------------------------------------
    size = 100
    letters, dot, adv, cap, (bx0, by0, bx1, by1) = wordmark(size, 0, 0)
    ww, wh = bx1 - bx0, by1 - by0
    wpad = 4
    wx = Xf(1, -bx0 + wpad, -by0 + wpad)
    letters, dot, *_ = wordmark(size, wx.tx, wx.ty)

    def wordmark_svg(fill, accent):
        return f'<path fill="{fill}" d="{letters}"/><path fill="{accent}" d="{dot}"/>'

    write(f"{LOGO}/tellybari-wordmark.svg",
          svg_doc((ww + 2 * wpad) * 2, (wh + 2 * wpad) * 2, wordmark_svg(C["fog50"], C["teal300"]),
                  ww + 2 * wpad, wh + 2 * wpad))
    write(f"{LOGO}/tellybari-wordmark-ink.svg",
          svg_doc((ww + 2 * wpad) * 2, (wh + 2 * wpad) * 2, wordmark_svg(C["ink900"], C["teal600"]),
                  ww + 2 * wpad, wh + 2 * wpad))

    def lockup(fill, accent, bg=None, scale=1.0):
        # Mark height = 1.62 x cap height; gap = 0.30 x mark height; the cap-height band is centred on the
        # mark's screen, so the wordmark reads as "coming out of" the TV.
        mark_h = cap * 1.62
        s = mark_h / MARK_H
        gap = mark_h * 0.30
        mx0 = Xf(s, -MARK_BOX[0] * s, -MARK_BOX[1] * s)  # mark top-left at (0, 0)
        baseline = (SCREEN[1] + SCREEN[3] / 2) * s + mx0.ty + cap / 2
        wx0 = MARK_W * s + gap - bx0
        ux0, uy0 = 0.0, min(0.0, baseline + by0)
        ux1, uy1 = wx0 + bx1, max(mark_h, baseline + by1)
        p = 0.12 * (uy1 - uy0)
        dx, dy = p - ux0, p - uy0
        W, H = ux1 - ux0 + 2 * p, uy1 - uy0 + 2 * p
        mx = Xf(s, mx0.tx + dx, mx0.ty + dy)
        l2, d2, *_ = wordmark(size, wx0 + dx, baseline + dy)
        body = (f'<rect width="{fmt(W)}" height="{fmt(H)}" fill="{bg}"/>' if bg else "")
        body += svg_mark(mx, f"l{fill[1:]}") + f'<path fill="{fill}" d="{l2}"/><path fill="{accent}" d="{d2}"/>'
        return svg_doc(W * scale, H * scale, body, W, H), W, H

    lk, LW, LH = lockup(C["fog50"], C["teal300"], scale=2)
    write(f"{LOGO}/tellybari-lockup-horizontal.svg", lk)
    lk_ink, *_ = lockup(C["ink900"], C["teal600"], scale=2)
    write(f"{LOGO}/tellybari-lockup-horizontal-ink.svg", lk_ink)

    # ---- Android resources -------------------------------------------------------------------------------------
    write(f"{RES}/drawable/ic_launcher_foreground.xml",
          vd_doc("Adaptive icon foreground: TellyBari mark inside the 66dp safe zone.", vd_mark(fg_xf)))
    bg_body = (
        '    <path android:pathData="M0,0 H108 V108 H0 Z">\n'
        '        <aapt:attr name="android:fillColor">\n'
        '            <gradient android:type="linear" android:startX="0" android:startY="0"\n'
        '                android:endX="0" android:endY="108"\n'
        f'                android:startColor="{argb(C["ink800"])}" android:endColor="{argb(C["ink950"])}" />\n'
        '        </aapt:attr>\n'
        '    </path>\n'
        '    <path android:pathData="M0,0 H108 V108 H0 Z">\n'
        '        <aapt:attr name="android:fillColor">\n'
        '            <gradient android:type="radial" android:centerX="54" android:centerY="50"\n'
        '                android:gradientRadius="50">\n'
        f'                <item android:offset="0" android:color="{argb(C["teal400"], 0.16)}" />\n'
        f'                <item android:offset="1" android:color="{argb(C["teal400"], 0.0)}" />\n'
        '            </gradient>\n'
        '        </aapt:attr>\n'
        '    </path>\n'
    )
    write(f"{RES}/drawable/ic_launcher_background.xml",
          vd_doc("Adaptive icon background: charcoal gradient with a restrained teal glow.", bg_body))
    house, screen, play = mark_paths(fg_xf)
    write(f"{RES}/drawable/ic_launcher_monochrome.xml",
          vd_doc("Themed (monochrome) icon layer: one colour, screen cut out. The system tints it.",
                 vd_solid(f"{house} {screen}", "#FFFFFFFF", even_odd=True) + vd_solid(play, "#FFFFFFFF")))
    splash_xf = mark_xf_for_canvas(108, 34.5)
    write(f"{RES}/drawable/ic_splash_mark.xml",
          vd_doc("Splash icon (Android 12+ / core-splashscreen): mark within the 2/3 circle mask.",
                 vd_mark(splash_xf)))

    # ---- TV banner 320x180 px (xhdpi = 160x90 dp) ---------------------------------------------------------------
    BW, BH = 320, 180
    b_size = 49.0
    bl, bd, badv, bcap, (bbx0, bby0, bbx1, bby1) = wordmark(b_size, 0, 0)
    b_mark_h = bcap * 1.62
    bs = b_mark_h / MARK_H
    b_gap = b_mark_h * 0.30
    b_total = MARK_W * bs + b_gap + (bbx1 - bbx0)
    bx = (BW - b_total) / 2
    bmx = Xf(bs, bx - MARK_BOX[0] * bs, BH / 2 - b_mark_h / 2 - MARK_BOX[1] * bs)
    b_screen_cy = (SCREEN[1] + SCREEN[3] / 2) * bs + bmx.ty
    bl, bd, *_ = wordmark(b_size, bx + MARK_W * bs + b_gap - bbx0, b_screen_cy + bcap / 2)
    banner = svg_doc(BW, BH, svg_background(BW, BH, "tb", bx + MARK_W * bs / 2, BH / 2, 150, 0.14)
                     + svg_mark(bmx, "tb") + f'<path fill="{C["fog50"]}" d="{bl}"/><path fill="{C["teal300"]}" d="{bd}"/>')
    write(f"{ROOT}/branding/logo/tellybari-tv-banner.svg", banner)
    os.makedirs(f"{RES}/drawable-xhdpi", exist_ok=True)
    render(banner, f"{RES}/drawable-xhdpi/tv_banner.png", BW, BH)
    render(banner, f"{EXPORTS}/tv-banner-320x180.png", BW, BH)
    render(banner, f"{EXPORTS}/tv-banner-1280x720-preview.png", 1280, 720)

    # ---- Exports ------------------------------------------------------------------------------------------------
    # Store icon: the visible 72x72 centre of the 108-unit adaptive canvas, full-bleed square (Play applies the mask).
    store = svg_doc(512, 512, f'<g transform="translate(-18,-18)">{icon_body}</g>', 72, 72)
    write(f"{LOGO}/tellybari-store-icon.svg", store)
    render(store, f"{EXPORTS}/store-icon-512.png", 512, 512)
    for px in (48, 96, 192, 1024):
        render(store, f"{EXPORTS}/app-icon-{px}.png", px, px)
    mark_svg = open(f"{LOGO}/tellybari-mark.svg").read()
    for px in (48, 128, 512):
        render(mark_svg, f"{EXPORTS}/mark-{px}.png", px, round(px * mh / mw))
    render(open(f"{LOGO}/tellybari-wordmark.svg").read(), f"{EXPORTS}/wordmark-on-dark.png", 1200,
           round(1200 * (wh + 2 * wpad) / (ww + 2 * wpad)))
    render(lk, f"{EXPORTS}/lockup-on-dark.png", 1600, round(1600 * LH / LW))
    render(lk_ink, f"{EXPORTS}/lockup-on-light.png", 1600, round(1600 * LH / LW))

    # Social preview 1280x640
    SW, SH = 1280, 640
    s_size = 112.0
    sl, sd, sadv, scap, (sbx0, sby0, sbx1, sby1) = wordmark(s_size, 0, 0)
    s_mark_h = scap * 1.62
    ss = s_mark_h / MARK_H
    s_gap = s_mark_h * 0.30
    s_total = MARK_W * ss + s_gap + (sbx1 - sbx0)
    sx = (SW - s_total) / 2
    top = 178
    smx = Xf(ss, sx - MARK_BOX[0] * ss, top - MARK_BOX[1] * ss)
    s_screen_cy = (SCREEN[1] + SCREEN[3] / 2) * ss + smx.ty
    sl, sd, *_ = wordmark(s_size, sx + MARK_W * ss + s_gap - sbx0, s_screen_cy + scap / 2)
    tag, tadv, _ = text_outline(TAGLINE_FONT, "Open the app. Watch TV.", 44, 0, 0, -0.005)
    tag, *_ = text_outline(TAGLINE_FONT, "Open the app. Watch TV.", 44, (SW - tadv) / 2, top + s_mark_h + 92, -0.005)
    sub_text = "Free, open-source live TV for Android TV, Google TV and phones"
    sub, sadv2, _ = text_outline(TAGLINE_FONT, sub_text, 26, 0, 0)
    sub, *_ = text_outline(TAGLINE_FONT, sub_text, 26, (SW - sadv2) / 2, top + s_mark_h + 146)
    social = svg_doc(SW, SH, svg_background(SW, SH, "sp", SW / 2, top + s_mark_h / 2, 560, 0.16)
                     + svg_mark(smx, "sp") + f'<path fill="{C["fog50"]}" d="{sl}"/><path fill="{C["teal300"]}" d="{sd}"/>'
                     + f'<path fill="{C["fog50"]}" d="{tag}"/><path fill="{C["fog300"]}" d="{sub}"/>')
    write(f"{LOGO}/tellybari-social-preview.svg", social)
    render(social, f"{EXPORTS}/social-preview-1280x640.png", SW, SH)

    # Launcher / splash previews (what the Android layers look like composed, and the themed icon).
    preview_launcher(fg_xf)

    # ---- Compose path data ---------------------------------------------------------------------------------------
    write_kotlin_brand()
    print(f"mark max radius = {MARK_MAX_RADIUS:.2f} design units; launcher mark radius 31.5dp of 33dp safe zone")


def preview_launcher(fg_xf: Xf):
    """Composite previews of the adaptive icon under common masks + themed icon + splash, for review."""
    S = 432
    icon = svg_doc(S, S, svg_background(108, 108, "p", 54, 50, 50) + svg_mark(fg_xf, "p"), 108, 108)
    full = Image.open(io.BytesIO(cairosvg.svg2png(bytestring=icon.encode(), output_width=S, output_height=S)))
    inner = full.crop((S * 18 // 108, S * 18 // 108, S * 90 // 108, S * 90 // 108)).resize((288, 288), Image.LANCZOS)

    def mask(kind):
        m = Image.new("L", (288, 288), 0)
        from PIL import ImageDraw
        d = ImageDraw.Draw(m)
        if kind == "circle":
            d.ellipse((0, 0, 287, 287), fill=255)
        elif kind == "squircle":
            d.rounded_rectangle((0, 0, 287, 287), radius=96, fill=255)
        else:
            d.rounded_rectangle((0, 0, 287, 287), radius=40, fill=255)
        return m

    sheet = Image.new("RGB", (4 * 308 + 20, 600), "#3A4045")
    for i, k in enumerate(["circle", "squircle", "rounded"]):
        tile = Image.new("RGB", (288, 288), "#3A4045")
        tile.paste(inner, (0, 0), mask(k))
        sheet.paste(tile, (20 + i * 308, 20))
    # themed icon: monochrome tinted on a pastel background (Android 13 style)
    house, screen, play = mark_paths(fg_xf)
    themed = svg_doc(288, 288, f'<rect width="108" height="108" fill="#CDE8E1"/>'
                     f'<path fill="#0E4A40" fill-rule="evenodd" d="{house} {screen}"/><path fill="#0E4A40" d="{play}"/>',
                     108, 108)
    timg = Image.open(io.BytesIO(cairosvg.svg2png(bytestring=themed.encode(), output_width=432, output_height=432)))
    timg = timg.crop((72, 72, 360, 360))
    tile = Image.new("RGB", (288, 288), "#3A4045")
    tile.paste(timg, (0, 0), mask("circle"))
    sheet.paste(tile, (20 + 3 * 308, 20))
    # small sizes
    for j, px in enumerate((48, 36, 24)):
        sm = inner.resize((px, px), Image.LANCZOS)
        t = Image.new("RGB", (px, px), "#3A4045")
        t.paste(sm, (0, 0), mask("circle").resize((px, px), Image.LANCZOS))
        sheet.paste(t, (20 + j * 80, 340))
    # splash on brand background
    splash_xf = mark_xf_for_canvas(108, 34.5)
    sp = svg_doc(240, 240, f'<rect width="108" height="108" fill="{C["ink900"]}"/>' + svg_mark(splash_xf, "sp"), 108, 108)
    simg = Image.open(io.BytesIO(cairosvg.svg2png(bytestring=sp.encode(), output_width=240, output_height=240)))
    sheet.paste(simg, (20 + 3 * 308 + 24, 340))
    sheet.save(f"{EXPORTS}/launcher-icon-preview.png")


def write_kotlin_brand():
    local = Xf(1, -MARK_BOX[0], -MARK_BOX[1])
    house, screen, play = mark_paths(local)
    (x0, y0, x1, y1), (sx0, sy0, sx1, sy1) = grad_pts(local)
    size = 100
    _, _, _, _, (bx0, by0, bx1, by1) = wordmark(size, 0, 0)
    letters, dot, adv, cap, _ = wordmark(size, -bx0, -by0)
    kt = f'''// GENERATED by branding/tools/build_branding.py — do not edit by hand; edit the generator and re-run it.
package com.riyadm.tellybari.core.designsystem.brand

/**
 * Path data for the TellyBari mark and wordmark. Same geometry as the SVG masters in branding/logo and the launcher icon.
 * Consumed by [TellyBariLogo], [TellyBariWordmark] and [TellyBariLockup].
 */
internal object TellyBrandPaths {{
    // --- Mark: viewport {fmt(MARK_W)} x {fmt(MARK_H)} -----------------------------------------------------------
    const val MARK_WIDTH = {fmt(MARK_W)}f
    const val MARK_HEIGHT = {fmt(MARK_H)}f

    /** House-shaped TV bezel with the screen cut out (use even-odd fill). */
    const val BEZEL = {kt_string(f"{house} {screen}", " " * 8)}
    const val SCREEN = {kt_string(f"{screen}", " " * 8)}
    const val PLAY = {kt_string(f"{play}", " " * 8)}

    /** Bezel gradient runs top-left -> bottom-right across the mark's bounding box. */
    const val BEZEL_GRADIENT_START_X = {fmt(x0)}f
    const val BEZEL_GRADIENT_START_Y = {fmt(y0)}f
    const val BEZEL_GRADIENT_END_X = {fmt(x1)}f
    const val BEZEL_GRADIENT_END_Y = {fmt(y1)}f
    const val SCREEN_GRADIENT_START_Y = {fmt(sy0)}f
    const val SCREEN_GRADIENT_END_Y = {fmt(sy1)}f

    /** Vertical centre of the screen, used to optically align the wordmark in the lockup. */
    const val SCREEN_CENTER_Y = {fmt(SCREEN[1] - MARK_BOX[1] + SCREEN[3] / 2)}f

    // --- Wordmark "TellyBari" (Montserrat SemiBold outlines, SIL OFL 1.1): viewport {fmt(bx1 - bx0)} x {fmt(by1 - by0)} ---
    const val WORDMARK_WIDTH = {fmt(bx1 - bx0)}f
    const val WORDMARK_HEIGHT = {fmt(by1 - by0)}f

    /** Baseline y within the wordmark viewport. */
    const val WORDMARK_BASELINE = {fmt(-by0)}f
    const val WORDMARK_CAP_HEIGHT = {fmt(cap)}f
    const val WORDMARK_LETTERS = {kt_string(f"{letters}", " " * 8)}

    /** The dot of the "i", drawn as a small play symbol in the accent colour. */
    const val WORDMARK_DOT = {kt_string(f"{dot}", " " * 8)}
}}
'''
    write(KT_BRAND, kt)


if __name__ == "__main__":
    main()
