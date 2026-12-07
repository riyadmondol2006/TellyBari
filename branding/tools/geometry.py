"""Shared geometry + text-outlining helpers for the TellyBari branding generator.

Everything is plain SVG path data (M/L/A/C/Q/Z), which Android VectorDrawable pathData and the Compose
PathParser both understand, so one geometry source feeds SVG masters, Android drawables and Compose vectors.
"""
from __future__ import annotations

import math
from dataclasses import dataclass


def fmt(v: float) -> str:
    s = f"{v:.2f}".rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


@dataclass(frozen=True)
class Xf:
    """Uniform scale + translate: p' = p * s + (tx, ty)."""

    s: float = 1.0
    tx: float = 0.0
    ty: float = 0.0

    def p(self, x: float, y: float) -> tuple[float, float]:
        return x * self.s + self.tx, y * self.s + self.ty

    def r(self, v: float) -> float:
        return v * self.s


def rounded_polygon(pts, radii, xf: Xf = Xf()) -> str:
    """Closed polygon with a circular fillet of radius radii[i] at vertex i (clockwise or counter-clockwise)."""
    n = len(pts)
    rs = radii if isinstance(radii, (list, tuple)) else [radii] * n
    pts = [xf.p(*p) for p in pts]
    rs = [xf.r(r) for r in rs]
    d = []
    for i in range(n):
        p0, p1, p2 = pts[i - 1], pts[i], pts[(i + 1) % n]
        v1 = (p0[0] - p1[0], p0[1] - p1[1])
        v2 = (p2[0] - p1[0], p2[1] - p1[1])
        l1, l2 = math.hypot(*v1), math.hypot(*v2)
        u1, u2 = (v1[0] / l1, v1[1] / l1), (v2[0] / l2, v2[1] / l2)
        ang = math.acos(max(-1.0, min(1.0, u1[0] * u2[0] + u1[1] * u2[1])))
        r = rs[i]
        if r <= 0:
            d.append(("L" if d else "M") + f"{fmt(p1[0])},{fmt(p1[1])}")
            continue
        t = r / math.tan(ang / 2)
        a = (p1[0] + u1[0] * t, p1[1] + u1[1] * t)
        b = (p1[0] + u2[0] * t, p1[1] + u2[1] * t)
        cross = u1[0] * u2[1] - u1[1] * u2[0]
        sweep = 1 if cross < 0 else 0
        d.append(("L" if d else "M") + f"{fmt(a[0])},{fmt(a[1])}")
        d.append(f"A{fmt(r)},{fmt(r)} 0 0 {sweep} {fmt(b[0])},{fmt(b[1])}")
    return " ".join(d) + " Z"


def rounded_rect(x, y, w, h, r, xf: Xf = Xf()) -> str:
    return rounded_polygon([(x, y), (x + w, y), (x + w, y + h), (x, y + h)], r, xf)


def play_triangle(cx, cy, h, r, xf: Xf = Xf()) -> str:
    """Equilateral play triangle pointing right, centred on its centroid (optically centred)."""
    w = h * math.sqrt(3) / 2
    pts = [(cx - w / 3, cy - h / 2), (cx + 2 * w / 3, cy), (cx - w / 3, cy + h / 2)]
    return rounded_polygon(pts, r, xf)


def circle(cx, cy, r, xf: Xf = Xf()) -> str:
    cx, cy = xf.p(cx, cy)
    r = xf.r(r)
    return (f"M{fmt(cx - r)},{fmt(cy)} A{fmt(r)},{fmt(r)} 0 1 1 {fmt(cx + r)},{fmt(cy)} "
            f"A{fmt(r)},{fmt(r)} 0 1 1 {fmt(cx - r)},{fmt(cy)} Z")


# ---------------------------------------------------------------------------------------------------------------
# Text outlining (HarfBuzz shaping for kerning + fontTools outlines)
# ---------------------------------------------------------------------------------------------------------------

def text_glyphs(fontfile: str, text: str, size: float, x: float = 0, y: float = 0, tracking_em: float = 0.0,
                pair_adjust_em: dict[int, float] | None = None):
    """Outline `text`. Returns (glyphs, advance, metrics); glyphs = list of (char, [(contour path, bounds)]).

    y is the baseline. Each glyph's contours are returned separately so callers can restyle parts
    (e.g. replace the dot of an "i").
    """
    import uharfbuzz as hb
    from fontTools.pens.boundsPen import BoundsPen
    from fontTools.pens.recordingPen import DecomposingRecordingPen
    from fontTools.pens.svgPathPen import SVGPathPen
    from fontTools.pens.transformPen import TransformPen
    from fontTools.ttLib import TTFont

    blob = hb.Blob.from_file_path(fontfile)
    face = hb.Face(blob)
    font = hb.Font(face)
    upem = face.upem
    buf = hb.Buffer()
    buf.add_str(text)
    buf.guess_segment_properties()
    hb.shape(font, buf, {"kern": True, "liga": False})
    tt = TTFont(fontfile)
    gs = tt.getGlyphSet()
    order = tt.getGlyphOrder()
    s = size / upem
    pen_x = 0.0
    glyphs = []
    for i, (info, pos) in enumerate(zip(buf.glyph_infos, buf.glyph_positions)):
        name = order[info.codepoint]
        rec = DecomposingRecordingPen(gs)
        gs[name].draw(rec)
        # split into contours
        contours, cur = [], []
        for op, args in rec.value:
            cur.append((op, args))
            if op in ("closePath", "endPath"):
                contours.append(cur)
                cur = []
        if cur:
            contours.append(cur)
        paths = []
        for c in contours:
            sp = SVGPathPen(gs, ntos=fmt)
            bp = BoundsPen(gs)
            m = (s, 0, 0, -s, x + (pen_x + pos.x_offset) * s, y - pos.y_offset * s)
            tp, tb = TransformPen(sp, m), TransformPen(bp, m)
            for op, args in c:
                getattr(tp, op)(*args)
                getattr(tb, op)(*args)
            paths.append((sp.getCommands(), bp.bounds))
        glyphs.append((text[info.cluster], paths))
        pen_x += pos.x_advance + tracking_em * upem + (pair_adjust_em or {}).get(i, 0.0) * upem
    os2 = tt["OS/2"]
    advance = (pen_x - tracking_em * upem) * s
    metrics = dict(cap=os2.sCapHeight * s, xheight=os2.sxHeight * s, ascender=tt["hhea"].ascent * s,
                   descender=-tt["hhea"].descent * s)
    return glyphs, advance, metrics


def kt_string(s: str, indent: str, width: int = 96) -> str:
    """Kotlin string literal, split into `"..." +` chunks at spaces/commands so lines stay under 140 columns."""
    import re as _re
    tokens = _re.findall(r"[A-Za-z]?[^A-Za-z]*", s)
    chunks, cur = [], ""
    for t in tokens:
        if cur and len(cur) + len(t) > width:
            chunks.append(cur)
            cur = ""
        cur += t
    if cur:
        chunks.append(cur)
    return (" +\n" + indent).join(f'"{c}"' for c in chunks)
