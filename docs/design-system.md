# TellyBari design system

Module: `:core:designsystem` (package `com.riyadm.tellybari.core.designsystem`). Shared by the 10-foot TV UI
(`:feature:tv`) and the phone/tablet UI (`:feature:mobile`). Brand assets and their generators live in
[`branding/`](../branding/README.md).

```
theme/      Tokens.kt (palette, roles, spacing, radius, motion, focus), Type.kt, TellyBariTheme.kt  -> Telly.*
component/  Focus, Surfaces, ListItem/Card, Buttons, Chips, Badges, ChannelLogo, Feedback, Scrims
icon/       TellyIcons (generated from branding/icons/*.svg)
brand/      TellyBariLogo, TellyBariWordmark, TellyBariLockup (path data generated from the logo masters)
preview/    @TellyPreviews, TellyPreviewSurface, TellyGallery (component showcase for previews + screenshots)
```

## 1. Principles

1. **Open the app, watch TV.** The UI frames live video; it never competes with it. Near-black cinematic
   surfaces, one teal accent, restrained gradients, no decoration that does not carry information.
2. **Legible from the sofa.** Many viewers are older. Type is large (TV body 18 sp), contrast is high (primary text
   >= 13:1 on every surface), targets are big (48 dp touch minimum, 64 dp large buttons on TV).
3. **Focus is unmistakable from 3 m.** Ring + scale + lifted surface, always together. Never colour alone.
4. **State is never colour alone.** Focused, selected and now-playing each have a shape/icon/label cue.
5. **Calm motion.** 150-250 ms, eased; everything collapses to instant under reduced motion. No blur anywhere
   (cheap TV boxes).
6. **Honest UI.** Components only show what the data says: no quality badge unless the playlist declares one,
   no progress bar without real guide data, a monogram instead of a guessed logo.

## 2. Tokens

Read tokens through `Telly.*` inside `TellyBariTheme`. Feature modules never hard-code colours, sizes or durations.

### Colour roles (`Telly.colors`)

| Role | Dark | Use |
| --- | --- | --- |
| `background` | Ink900 `#0B0E10` | App background |
| `surface` | Ink850 `#101417` | Panels, sidebars |
| `surfaceRaised` | Ink750 `#1A2125` | Cards, chips at rest |
| `surfaceHigh` | Ink700 `#212A2F` | Dialogs, secondary buttons, logo plates |
| `surfaceFocused` / `onSurfaceFocused` (new) | Ink650 `#2E3B42` / Fog50 | Focused row/card/chip ("lift") |
| `selected` / `onSelected` (new) | Teal800 `#0A4F45` / Fog50 | Selected-but-not-focused items |
| `scrim` / `scrimStrong` | `#070A0B` at 80 % / 90 % | Overlays on live video |
| `outline` / `outlineStrong` | Ink600 / Ink500 | Dividers, chip outlines |
| `textPrimary` / `textSecondary` / `textTertiary` | Fog50 / Fog300 / Fog500 | Text (tertiary: large or non-essential only) |
| `accent` / `accentBright` / `accentMuted` / `onAccent` | Teal400 / Teal300 / Teal800 / Teal950 | Primary actions, highlights |
| `focus` / `focusInner` | Teal300 / Ink950 | Focus ring / the dark gap inside it |
| `live` / `onLive` | `#D93036` / White | LIVE badge |
| `favorite` | Amber `#FFC857` | Favourite star |
| `error` / `warning` | `#FF7A7A` / `#FFB547` | Error and warning icons/text |
| `brandGradientStart` / `brandGradientEnd` (new) | Teal300 / Teal500 `#10A88F` | Brand moments only |

Variants: **True black** (OLED: black background, darker surfaces), **High contrast** (applied on top of either;
white text, white focus ring on a black gap, *inverse focus*: the focused item turns near-white with near-black
content). Simple Mode implies high contrast, reduced motion, at least LARGE text and a stronger focus treatment.

Monogram tints: `TellyMonogramPalette.tints` — eight muted (container, initials) pairs (teal, blue, indigo, violet,
rose, amber, green, slate).

### Type (`Telly.type`)

Platform sans-serif (correct Bengali shaping via the system Noto fonts). TV / phone sizes in sp, scaled by the
user's text-size setting:

| Style | TV | Phone | Use |
| --- | --- | --- | --- |
| `channelNumberHero` | 56 | 44 | Number entry, zap banner number |
| `display` | 34 | 28 | Screen titles, error titles on TV |
| `headline` | 26 | 22 | Section headers on TV |
| `title` | 22 | 18 | Large buttons, section headers on phone |
| `rowTitle` | 20 | 16 | Channel names in lists |
| `body` / `bodyStrong` | 18 | 15 | Body text, buttons |
| `caption` | 16 | 13 | Now/next, secondary lines |
| `label` | 14 | 12 | Badges |
| `number` | 20 | 15 | Tabular channel numbers |

### Spacing, radius, motion, focus

| Token | Values |
| --- | --- |
| `Telly.spacing` | 2, 4, 8, 12, 16, 24, 32, 48 dp; TV safe area 48 x 27 dp; `minTouchTarget` 48 dp; `listFocusPadding` 16 dp (new) |
| `Telly.radius` | `xs` 4 (new), `sm` 8, `md` 12 (rows), `lg` 16 (cards), `xl` 24, `pill` |
| `Telly.motion` | `fast` 150, `medium` 200, `slow` 250 ms; `ambient` 1100 ms loop (new); emphasized-decelerate enter, emphasized-accelerate exit, standard; `duration(ms)` returns 0 under reduced motion |
| `Telly.focus` | ring 3 dp, gap 2 dp; scale: rows 1.03 (`scale`), cards and chips 1.06 (`scaleLarge`), buttons and icon buttons 1.08 (new `scaleSmall`); `outset` = gap + ring. Simple Mode: ring 4 dp, gap 3 dp, 1.04 / 1.08 / 1.10 |

### Token changes in this pass

| Token | Before | After | Why |
| --- | --- | --- | --- |
| `Palette.LiveRed` (`colors.live`) | `#FF5A5F` | `#D93036` | White "LIVE" text was 3.05:1 (fails AA); now 4.74:1 |
| `Dark.scrim` | `#B3070A0B` (70 %) | `#CC070A0B` (80 %) | Secondary text over a white frame was 3.62:1; now 5.27:1 |
| `TrueBlack.scrim` | `#C7000000` | `#CC000000` | Same floor as Dark |
| `TellyFocus.scale` | 1.04 | 1.03 | Wide rows overflowed their neighbours/sidebar |
| Simple Mode focus | ring 4, scale 1.05 / 1.07 | ring 4, gap 3, scale 1.04 / 1.08 / 1.10 | Stronger cue on cards and controls, calmer rows |
| Added (defaults, additive) | — | `surfaceFocused`, `onSurfaceFocused`, `selected`, `onSelected`, `brandGradientStart/End`, `Palette.Ink650`, `Palette.Teal500`, `TellyMonogramPalette`, `radius.xs`, `spacing.listFocusPadding`, `motion.ambient`, `focus.scaleSmall`, `focus.outset` | — |

All existing names and accessors are unchanged.

## 3. Focused vs selected vs now playing

| State | Shape / icon cue | Colour cue | Accessibility |
| --- | --- | --- | --- |
| **Focused** (D-pad/keyboard) | Outer ring with a dark gap, scale up (TV), raised z-order | `surfaceFocused` (inverse in high contrast) | Framework focus |
| **Selected** | Leading selection bar (rows) or check mark (chips, rows) | `selected` container | `selected` semantics + "Selected" |
| **Now playing** | Three equaliser bars (static under reduced motion) | Accent bars | "Now playing" |
| **Pressed** (OK held) | Scale eases back towards rest | — | — |
| **Disabled** | Tertiary content; on TV still focusable (focus never disappears), no scale | — | `disabled` |

States combine: a focused, selected, playing row shows ring + bar + check + bars. Precedence for the container
colour is focused > selected > rest.

## 4. Focus system (TV)

- **`TellyTvSurface`** — the TV primitive. Wraps `androidx.tv.material3.Surface` (focus, OK click, OK long-press via
  `repeatCount`, accessibility) and adds the Telly treatment. tv-material's own scale/border/glow are switched off
  because its scale animation ignores reduced motion. One press = one action: click fires on key-up, long-press
  fires once at the first repeat and suppresses the click.
- **`TellyMobileSurface`** — touch counterpart: Material 3 ripple, click + long-press with haptics; keyboard focus
  shows the ring without scaling.
- **`TellySurface`** — picks one of the two by `Telly.isTv`. Higher-level components use it.
- **Size the content, not the surface.** tv-material's Surface does not pass minimum constraints on to its content
  (its own Button sizes its content for the same reason), so `Modifier.size()` on a TV surface leaves the content
  wrap-sized at the start. Telly components size their content; do the same in custom surfaces.
- **Custom focusables** (e.g. EPG grid cells drawn with foundation): `val ind = rememberTellyFocusIndication(
  interactionSource, TellyFocusVariant.Card)` then `Modifier.tellyFocusIndicator(ind, shape)` as the outermost
  modifier, followed by `.focusable(interactionSource = interactionSource)`.

Rules for screens:

- The ring is drawn **outside** the item: give lazy lists/rows `contentPadding = PaddingValues(Telly.spacing
  .listFocusPadding)` (or at least `Telly.focus.outset` + the scale overflow) so it is never clipped.
- Every screen/overlay must request initial focus on a sensible element (`ErrorPanel` does this itself on TV).
- Keep disabled items focusable on TV; never remove the focused item from composition without moving focus first.

## 5. Components

| Component | Use it for | Notes |
| --- | --- | --- |
| `TellyListItem` | Channel lists, settings, pickers | `leading`/`trailing` slots; `selected` (null = not selectable); `nowPlaying` |
| `TellyCard` | Tiles in grids and rails | Larger focus scale; content colour via `LocalContentColor` |
| `TellyButton` | Actions | `Primary` (one per screen), `Secondary`, `Quiet`; `Large` (64 dp TV / 56 dp phone) is the default in Simple Mode |
| `TellyIconButton` | Player controls, toolbars | Mandatory `contentDescription`; `selected` for toggles |
| `TellyFilterChip` | Category / country / language / group filters | Check mark when selected; optional tabular `count` |
| `LiveBadge` | Live channels/programs | Dot + "LIVE"/"লাইভ" |
| `QualityBadge` | Declared quality ("1080p") | Only when the playlist declares it |
| `TellyBadge` | "Geo-blocked", "Not 24/7", … | Text mandatory; `Neutral` / `Accent` / `Warning` |
| `FavoriteMark` | Favourite channels | Filled star, announced "Favorite" |
| `NowPlayingIndicator` | The channel currently playing | Animated bars; static under reduced motion |
| `ChannelNumberBadge` | Channel numbers in rows/banners | Latin tabular digits (match the remote), min width for alignment |
| `ProgramProgressBar` | Progress of the current program | Only with real EPG data |
| `ChannelLogo` | Every channel logo | Fixed size (no layout jump), contain-fit, `Dark`/`Light` plate, monogram fallback (TV glyph if the name is empty too); loads only http(s) |
| `SectionHeader` | Group titles | Heading semantics, optional trailing slot |
| `TellyLoadingIndicator` | Loading states | Brand arc + play symbol; static + label under reduced motion |
| `ErrorPanel` | Stream/playlist/network failures | Icon, plain-language title + message, large primary + optional secondary; auto-focus on TV |
| `VideoScrim` / `Modifier.videoScrim` / `Modifier.fullScrim` | Anything drawn over live video | Eased gradient; keep text in the first 40 % from the edge |
| `TellyBariLogo` / `TellyBariWordmark` / `TellyBariLockup` | Brand moments (About, empty states) | Vector, same geometry as the launcher icon |
| `TellyIcons.*` | All icons | 63 originals, see `branding/exports/icons-contact-sheet.png` |
| `contentAwareAccent()` / `secondaryContentColor()` | Custom row content | Follow the surface; correct on inverse (high-contrast) focus |

Writing tips: error titles say what happened in plain words ("This channel is not working right now"), messages
say what the viewer can do; technical detail goes in `ErrorPanel(details = …)`.

### Icons

Add or edit an icon by editing/adding `branding/icons/<name>.svg` (24 x 24, `stroke-width="2"`, round caps/joins,
`currentColor`; `<path>`, `<circle>`, `<rect>` only; `fill="currentColor"` for solid parts), add a one-line
description to `DOCS` in `branding/tools/build_icons.py`, then run `python3 branding/tools/build_icons.py`.
Do not use `material-icons-extended`.

## 6. Motion

- Durations come from `Telly.motion` (`fast` 150 for focus, `medium` 200 for content changes, `slow` 250 for
  panels). Use `motion.duration(ms)` so they become 0 under reduced motion.
- Enter with `motion.enter` (decelerate), exit with `motion.exit` (accelerate), in-place changes with
  `motion.standard`.
- Looping indicators use `motion.ambient` and must render a meaningful static state when `motion.reduced`.
- Never delay a remote-control response behind an animation; never animate layout of a list while the user zaps.
- No blur, no parallax, no full-screen fades longer than 250 ms.

## 7. Accessibility and contrast

WCAG 2.x ratios computed with `branding/tools/contrast.py` (alpha colours composited over the stated background):

| Pair | Ratio |
| --- | --- |
| textPrimary Fog50 on background Ink900 | 17.77 |
| textPrimary on surfaceHigh Ink700 | 13.42 |
| textSecondary Fog300 on background | 9.06 |
| textSecondary on surfaceHigh | 6.84 |
| textTertiary Fog500 on background | 5.48 |
| textTertiary on surfaceHigh (large/non-essential text only) | 4.13 |
| onSurfaceFocused Fog50 on surfaceFocused Ink650 | 10.59 |
| secondaryContentColor (Fog50 at 74 %) on surfaceFocused | 6.66 |
| secondaryContentColor on background | 9.89 |
| onSelected Fog50 on selected Teal800 | 8.69 |
| Selection bar Teal300 on selected Teal800 | 5.77 |
| onAccent Teal950 on accent Teal400 (primary button) | 7.66 |
| onAccent on accentBright Teal300 (focused primary button) | 10.42 |
| accent Teal400 on background | 8.67 |
| White "LIVE" on live `#D93036` | 4.74 |
| live `#D93036` badge shape on background | 4.08 |
| Favourite amber on surfaceFocused | 7.50 |
| error `#FF7A7A` on background | 7.67 |
| warning `#FFB547` on surfaceHigh | 8.32 |
| Focus ring Teal300 on its dark gap Ink950 | 12.15 |
| Focus ring Teal300 on surfaceFocused | 7.03 |
| High contrast: focused content Ink950 on focused surface Fog50 | 18.31 |
| High contrast: white ring on black gap | 21.00 |
| Over a pure-white video frame + `scrim` (80 %): textPrimary / textSecondary | 10.34 / 5.27 |
| Over a pure-white video frame + `scrimStrong` (90 %): textPrimary / textSecondary | 14.70 / 7.49 |
| Same, at the 40 % point of a `VideoScrim` gradient: textPrimary / textSecondary | 10.02 / 5.11 |
| Monogram initials on their tint (8 tints) | 7.35 to 8.55 |

Other rules:

- Every interactive element has text or a content description; decorative images use `contentDescription = null`.
  Badges collapse into a single spoken description ("Live", "Quality: 1080p", "Channel 12").
- Touch targets >= 48 dp (rows 56 dp, chips and buttons 48 dp, icon buttons 48 dp; large buttons 56 dp).
- Secondary/accent colours inside rows are derived from `LocalContentColor`, so they stay visible on the inverse
  focused surface of high-contrast mode.
- Monogram text is sized to the plate (independent of font scale) so it cannot overflow; all other text scales.
- Bengali: strings live in `values-bn`; monogram initials keep grapheme clusters and conjuncts intact.

## 8. Previews and screenshot tests

- Every component has a `@TellyPreviews` preview (TV 960 dp with television ui mode, phone 411 dp) in
  `preview/ComponentPreviews.kt`. Wrap previews in `TellyPreviewSurface`.
- `rememberPreviewFocusedInteractionSource()` shows focus on several items at once (previews/tests only).
- Screenshot tests (Robolectric native graphics + Roborazzi, test-only dependencies) render `TellyGallery`
  sections at TV and phone widths with reduced motion:

  ```bash
  ./gradlew :core:designsystem:testDebugUnitTest -Proborazzi.record=true   # (re)write baselines
  ./gradlew :core:designsystem:testDebugUnitTest -Proborazzi.verify=true   # compare with baselines
  ```

  Baselines: `core/designsystem/src/test/screenshots/*.png`.
