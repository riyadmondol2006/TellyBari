#!/usr/bin/env python3
"""WCAG 2.x contrast ratios for TellyBari colour pairs. Run: python3 branding/tools/contrast.py [fg bg ...]"""
import sys


def lin(c):
    c /= 255
    return c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4


def rgb(h):
    h = h.lstrip("#")[-6:]
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def over(fg_hex_alpha, bg):
    """Composite #AARRGGBB over an opaque bg."""
    h = fg_hex_alpha.lstrip("#")
    a = int(h[:2], 16) / 255
    f = rgb(h[2:])
    b = rgb(bg)
    return "#%02X%02X%02X" % tuple(round(f[i] * a + b[i] * (1 - a)) for i in range(3))


def lum(h):
    r, g, b = rgb(h)
    return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)


def ratio(a, b):
    la, lb = sorted((lum(a), lum(b)), reverse=True)
    return (la + 0.05) / (lb + 0.05)


if __name__ == "__main__":
    args = sys.argv[1:]
    for i in range(0, len(args), 2):
        print(f"{args[i]} on {args[i+1]}: {ratio(args[i], args[i+1]):.2f}")
