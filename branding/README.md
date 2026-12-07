# TellyBari branding

Original identity for TellyBari. The mark combines a **house** silhouette (*bari* = home), a **TV** bezel with a
16:9 screen, and a **play** symbol. The wordmark is Montserrat SemiBold converted to outlines, slightly tightened,
with the dot of the "i" drawn as a small play symbol in the accent colour.

Everything here is generated from one geometry source so the SVG masters, the Android resources, the PNG exports
and the Compose logo can never drift apart.

```bash
python3 branding/tools/build_branding.py   # mark, wordmark, lockups, launcher/splash/banner, exports, Compose paths
python3 branding/tools/build_icons.py      # UI icon set: branding/icons/*.svg -> TellyIcons.kt + contact sheet
```

Requirements: python3 with `cairosvg`, `Pillow`, `fontTools`, `uharfbuzz`; the Montserrat font (SemiBold, Medium).

## Sources (`logo/`)

| File | What |
| --- | --- |
| `tellybari-mark.svg` | Full-colour mark (self-contained: the screen is filled, so it works on any background) |
| `tellybari-mark-mono.svg` | One-colour mark, screen cut out (stamps, themed icons, embossing) |
| `tellybari-app-icon.svg` | Launcher composition on the 108-unit adaptive canvas (background + mark) |
| `tellybari-store-icon.svg` | Visible 72-unit centre of the adaptive canvas, used for the 512 px store icon |
| `tellybari-wordmark.svg` / `-ink.svg` | Outlined wordmark for dark / light backgrounds |
| `tellybari-lockup-horizontal.svg` / `-ink.svg` | Mark + wordmark for dark / light backgrounds |
| `tellybari-tv-banner.svg` | Android TV banner source (320 x 180) |
| `tellybari-social-preview.svg` | Repository social preview source (1280 x 640) |

## Generated Android resources (`app/src/main/res`)

| Resource | Notes |
| --- | --- |
| `drawable/ic_launcher_foreground.xml` | Mark centred; farthest point 31.5 dp from centre (safe zone radius 33 dp) |
| `drawable/ic_launcher_background.xml` | Ink800 -> Ink950 vertical gradient + 16 % teal radial glow |
| `drawable/ic_launcher_monochrome.xml` | Themed-icon layer (Android 13+), screen cut out |
| `drawable/ic_splash_mark.xml` | Splash icon; farthest point 34.5 units of the 36-unit (2/3) splash mask radius |
| `drawable-xhdpi/tv_banner.png` | 320 x 180 px = 160 x 90 dp, mark + wordmark |
| `mipmap-anydpi-v26/ic_launcher*.xml` | Adaptive icon (minSdk 26, so no legacy PNG mipmaps are needed) |

## Exports (`exports/`)

`store-icon-512.png` (Google Play / F-Droid), `social-preview-1280x640.png`, `tv-banner-320x180.png`,
`app-icon-{48,96,192,1024}.png`, `mark-{48,128,512}.png`, `wordmark-on-dark.png`, `lockup-on-{dark,light}.png`,
`launcher-icon-preview.png` (circle / squircle / rounded masks, themed icon, 48/36/24 px, splash) and
`icons-contact-sheet.png`.

## Colours

| Role | Hex |
| --- | --- |
| Logo gradient start (Teal300) | `#4FE0C4` |
| Logo gradient end (Teal500) | `#10A88F` |
| Accent (Teal400) | `#19C3A6` |
| Screen / background (Ink900 -> Ink950) | `#0B0E10` -> `#07090A` |
| Icon background top (Ink800) | `#141A1D` |
| Play symbol / wordmark on dark (Fog50) | `#F2F6F5` |
| Wordmark on light (Ink900) / its dot (Teal600) | `#0B0E10` / `#0E8F7A` |

## Usage rules

- Keep clear space of at least the screen height of the mark around the logo.
- Do not recolour the mark outside the variants above, add effects (glow, blur, outlines), rotate or stretch it.
- Minimum size: mark 16 px; lockup 96 px wide. Below 24 px prefer the mark alone.
- The play symbol always points right and stays light on the dark screen.

## Licences

- Logo artwork: part of TellyBari, GPL-3.0 like the rest of the repository.
- Wordmark letterforms are outlines of **Montserrat** (Copyright The Montserrat Project Authors, SIL Open Font
  License 1.1). Converting glyphs to outlines in a logo is permitted by the OFL; no font file is bundled.
