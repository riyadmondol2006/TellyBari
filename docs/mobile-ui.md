# Phone / tablet interface (`:feature:mobile`)

Entry point: `MobileApp()` (package `com.riyadm.tellybari.feature.mobile`), called by `MainActivity` inside
`TellyBariTheme(settings, isTv = false)`. Material 3, touch first, every control works with a finger, TalkBack and a
keyboard. All state that matters for playback lives in the shared `WatchViewModel`; the mobile module only adds
UI state (selected tab, More sub-page, fullscreen, open sheets) and one small ViewModel for favorite groups.

```
MobileApp.kt                  root: geometry, effects (orientation, immersive, PiP), events, Back, sheets/dialogs
layout/MobileGeometry.kt      pure layout maths (unit-tested)
app/                          MobileAppState (tabs, More stack, fullscreen flags), MobileNav, bottom bar / rail /
                              mini player bar, start-up screens
player/                       PlayerHost (the one video surface + overlays), controls, banner, error/status overlays,
                              channel panel, gestures (GestureMath is pure + tested), window effects (PiP, bars, orientation)
live/                         Live TV tab, current-channel card, quick actions + their sheets
home/                         Home sections (HomeViewModel)
channels/                     Channels tab, channel row, filter chips + pickers, long-press actions sheet
favorites/                    Favorites tab, MobileFavoritesViewModel, Reorder (pure + tested), group editor
guide/                        touch program guide, GuideMath (pure + tested)
more/                         More tab, every settings section, sources, diagnostics, About, licences, backup/restore
common/                       sheets, dialogs (PIN, text input, confirm), time formatting, URL redaction, modifiers
```

## Layout: one video surface, never recreated

`MobileGeometry.compute()` turns window size, insets, tab, fullscreen and "is a channel tuned" into rectangles for the
navigation (bottom bar or rail), the tab content, the mini player bar and the player. `MobileApp` places each region
with absolute offsets inside one full-window `Box`, and composes `PlayerHost` **unconditionally in a fixed slot**, so
switching tabs, rotating, going fullscreen or into picture-in-picture only moves/resizes the same `VideoSurface`
(SurfaceView); playback is never interrupted by the UI.

| Situation | Navigation | Player |
| --- | --- | --- |
| Phone portrait, Live TV | Bottom bar | `INLINE`: 16:9 at the top (below the status bar) |
| Wide window (landscape >= 600 dp content), Live TV | Rail | `SIDE`: 16:9 at the top of the left pane; lineup in the right pane |
| Any other tab | Bar or rail | `MINI`: 16:9 thumbnail in the mini player bar above the navigation (tap = Live TV) |
| Fullscreen / picture-in-picture | none | `FULLSCREEN`: whole window, system bars hidden |
| Nothing tuned (start-up "home screen") | Bar or rail | `HIDDEN` (zero size); Live TV shows the Home sections |

Rail when the window is >= 600 dp wide or a phone is sideways (height < 480 dp). Chrome heights grow with the font
scale (labels never clip). Content padding comes from the geometry (status bar, cutouts, gesture handle); the keyboard
is handled in the layout phase (`imeOverlapPadding`) so the IME animation never recomposes the screen.

## Navigation

- Tabs: **Live TV, Channels, Favorites, Guide, More** (own item component: selection = filled pill + bold label +
  `Role.Tab`/selected semantics). Each tab's scroll state survives tab switches (`SaveableStateHolder`).
- Start destination from `WatchViewModel.state.startDestination`, applied once: PLAYER → Live TV, CHANNEL_LIST →
  Channels, FAVORITES → Favorites, HOME → Live TV showing the Home sections (no automatic playback). Home is also in
  More › Home.
- Back, in order: close the fullscreen channel panel → leave fullscreen → close a More sub-page → go to Live TV → (if
  "Ask before exiting") Exit dialog → system default (the system Back-to-home animation). Sheets/dialogs handle Back
  themselves.
- One-shot events: `WatchEvent.Message` → snackbar; `SleepTimerEnded` → "Goodnight" then `finish()` after 3 s;
  `OpenChannelList` → leaves fullscreen and opens Channels.

## Live TV

Portrait: player, then the current channel card (number, logo, name, LIVE, quality — measured decoded size while
playing, otherwise what the playlist declares — now/next with time range, minutes left and progress, or "Program
information unavailable"; playlist notes such as "Not on air all day"), a row of quick actions and the lineup with its
filter chips. Quick actions (Simple Mode hides Audio and Picture size): Favorite, Program guide (now/next sheet with an
"Open the full program guide" button), Audio, Subtitles (from the engine's `TrackOptions`; "only one audio track" /
"no subtitles" when that is the truth), Picture size (Fit / Fill / Stretch / Zoom with plain explanations), Sleep timer
(Off, 15–120 min; the tile shows the minutes left), Channel info, Last channel.

### Player overlays

- **Tap** shows controls (auto-hide after 4 s, 8 s in Simple Mode; not while paused or failed).
  Inline: LIVE, sleep-timer minutes, PiP, options, previous / play-pause / next, full screen.
  Fullscreen: back, number + name + current programme, favorite, PiP, options, previous / play-pause / next,
  "Channels" (slide-in panel), exit full screen.
- **Channel banner** on every channel change (number, logo, name, LIVE, now/next; the first-run touch hint).
- **Status**: "Connecting…" / "Trying another source…" / "Loading…" pill; "Paused" pill.
- **Failure**: plain-language `Labels.failureMessage` + large **Try again** / **Next channel** (`ErrorPanel` in
  fullscreen, a compact version inline). Network loss recovers automatically (WatchViewModel).
- Optional **diagnostics overlay** ("Show playback details on screen"): stream host/path without credentials or query.

### Fullscreen and orientation (phones)

- Turning the phone sideways on Live TV enters fullscreen; the fullscreen button forces landscape (sensor landscape).
- Leaving fullscreen while sideways holds portrait until the phone is held upright, then releases the request so
  auto-rotate works again (also released when the user leaves Live TV). Turning a phone upright while the button-forced
  landscape is active ends fullscreen. Tablets never get orientation requests (Android 16 ignores them there anyway).
- System bars hidden (swipe to peek); controls respect `safeDrawing` (cutouts). Sheets opened over fullscreen hide
  the bars in their own window too.
- **Slide-in channel panel**: the shared lineup + filter chips; opens from the "Channels" button or an edge swipe that
  starts *just inside* the system Back-gesture area; tap outside / Back / × closes it.

## Gestures (Settings › Touch gestures; every gesture has a button)

| Gesture | Where | Setting |
| --- | --- | --- |
| Tap | video | always (shows/hides controls) |
| Double tap | video | `doubleTapToFavorite` (off by default) |
| Swipe up = next channel, swipe down = previous | video (middle 40 % when brightness/volume is on) | `swipeToZap` |
| Vertical drag on the left / right edge = brightness / volume | fullscreen only, outer 30 % each | `brightnessVolumeGestures` (off by default) |
| Swipe right from the left edge = channel panel | fullscreen | always in fullscreen |

`gesturesEnabled = false` turns all of them off except tap. Touches that start inside the system gesture insets
(Back edges, home handle) are ignored, so system navigation always wins. Brightness is a window attribute (reset when
leaving fullscreen); volume uses `AudioManager` on the music stream. No permissions. Classification is pure and
unit-tested (`GestureMath`).

## Picture-in-picture

- Auto-enter when leaving the app while a channel plays and `autoPictureInPicture` is on: API 31+
  `setAutoEnterEnabled(true)` (params kept current: aspect ratio from the decoded video size, clamped to 1:2.39–2.39:1;
  source-rect hint = the player's rectangle; seamless resize); API 26–30 `addOnUserLeaveHintListener`.
- PiP button in the controls when the device supports PiP; refused by the system → a plain message.
- PiP shows video only. Previous / play-pause / next in the PiP window come from the playback engine's Media3
  `MediaSession` (verified on the Pixel 6), so no RemoteActions/broadcast receiver were added.
- Closing the PiP window stops the stream (`WatchLifecycleEffect`, ON_STOP); expanding it returns to the Live TV layout.

## Start-up states

Full-screen and branded: Starting (logo), LoadingChannels (lockup, spinner, determinate bar when progress is known),
FindingChannel ("Trying channel x of y" + Cancel → Channels), NoInternet (retries automatically + Try again),
LoadFailed (Try again), NoWorkingChannel (Try again / Browse channels → Channels, picking a channel ends start-up).

## Channels, Favorites, Guide

- **Channels**: search as you type (`SearchViewModel`, debounced; at most 200 results), the lineup filter chips —
  All, Favorites (group picker when there are several groups), Recently watched, Categories / Countries / Languages
  pickers with channel counts and search; choosing a filter is also what next/previous goes through (DECISIONS D6).
  `LazyColumn` keyed by channel id; now-playing titles are queried only for the rows on screen. Row: number, logo,
  name, now playing, favorite star toggle, now-playing bars. Tap = watch (and go to Live TV), long-press (or the
  TalkBack action "Channel options") = actions sheet: Watch, favorite, add to favorite groups, channel number (custom
  or automatic), hide, block, channel info. Phone held sideways: search and filters share one row.
- **Favorites**: groups as chips (+ New group), the selected group in the user's order. Reorder by pressing and
  holding the drag handle, or "Edit order" (Move up / Move down / Remove buttons). Every row also exposes Move up /
  Move down / Remove as TalkBack custom actions, and a spoken "Moved to position n". Optimistic local order, persisted
  through `FavoritesRepository.reorder`. Group management: create, rename, delete (the built-in group cannot be deleted).
- **Guide**: channel column + horizontally scrolling 30-minute timeline (drag/fling), blocks sized by duration, now
  line, LIVE marker, reminder bell, sticky titles, "Program information unavailable" rows. Day chips (Today, Tomorrow,
  two more days), Earlier / Now / Later buttons (accessible alternatives to dragging), the same filter chips. Only
  visible rows load programmes (`GuideViewModel.setVisibleRows`); the ViewModel's 6-hour window is recentred as you
  scroll. Tap a live programme = watch; tap a future/past one (or long-press any) = details sheet with Remind me /
  Cancel reminder. `POST_NOTIFICATIONS` is requested on Android 13+ only at that moment; if refused, a plain
  explanation is shown and no reminder is set. Programme guide off → a message with "Turn on".

## More / Settings

More: Home, then General, Playback, Channels, Appearance, Accessibility, Touch gestures, Program guide, Parental
controls, Advanced, About. In Simple Mode with "Hide technical settings", Playback and Advanced are hidden (a note says
how to show them). Rows wrap their text (Bengali and large fonts never truncate).

| Section | Settings / actions |
| --- | --- |
| General | App language (System / English / বাংলা, applied by MainActivity), preferred country, preferred channel language, when TellyBari opens (+ channel picker for "chosen channel" / "chosen favorite"), which list next/previous goes through |
| Playback | Buffering, give-up timeout, automatic retries, picture size, preferred audio language, subtitles on/off + language, video decoding, channel-info duration |
| Channels | Update now (+ status: updating / last updated / failed), update interval, sort order, hide not-working channels, hidden channels (show again), blocked channels (unblock; needs the PIN when one is set), favorite groups |
| Appearance | Theme, text size, channel list width (used by the fullscreen panel), animations |
| Accessibility | Simple Mode, high contrast, reduce motion, large text (replaced by a note in Simple Mode, which includes them), show channel info longer, ask before exiting, hide technical settings (Simple Mode) |
| Touch gestures | All gestures above; picture-in-picture when leaving the app (only if the device supports PiP) |
| Program guide | Guide on/off, update now, interval, guide sources, time zone (device or any zone, searchable) |
| Parental controls | Set PIN (twice), change PIN (current, new, confirm), turn off (current PIN); locked categories (PIN first) |
| Advanced | Channel lists (M3U) add / enable / remove (built-in IPTV-org cannot be removed), guide sources add / enable / remove, playback details overlay, playback details page (log), back up / restore (Storage Access Framework, user-picked file, 5 MB read limit, nothing uploaded), clear image cache, restore defaults (confirmation) |
| About | Lockup, tagline, version (from the package), developer riyadm, GPL-3.0, IPTV-org attribution, privacy text, open-source libraries |

Not shown on mobile (see KNOWN_ISSUES.md): Remote control section (TV only), layout density, background channel check.

## Accessibility, Simple Mode, Bengali

- Every interactive element has text or a content description; toggles expose On/Off, chips and tabs expose
  selection; the zap banner name, errors and search counts are polite live regions; PIN errors are assertive.
- Touch targets >= 48 dp (chips, icon buttons, rows 56 dp+, quick-action tiles 96 × 80 dp).
- Simple Mode: theme gives bigger text / high contrast / reduced motion; the UI shows fewer quick actions, keeps
  controls visible longer and hides technical settings; the lineup starts in Favorites (WatchViewModel).
- All strings are in `strings.xml` (shared in `:core:ui`, mobile-only in `feature/mobile/src/main/res`) with Bengali
  translations; the brand stays "TellyBari" (D10).

## Testing (what actually ran)

**JVM unit tests** — `./gradlew :feature:mobile:testDebugUnitTest` (37 tests, all pass): `MobileGeometryTest` (12),
`GestureMathTest` (11), `GuideMathTest` (8), `ReorderTest` (4), `FormatTest` (2).

**Robolectric + Roborazzi screenshot tests** — `MobileScreenshotTest` (11, pass, also with `-Proborazzi.verify=true`):
the real `MobileApp` (real ViewModels and layout) against a fake `AppGraph` with synthetic "Demo …" channels, at
411 × 914 dp: Live TV (normal, Simple Mode, Bengali, 1280 × 800 dp tablet landscape), Channels, Favorites, Guide,
More, Home, start-up loading, no working channel. Baselines in `feature/mobile/src/test/screenshots/`. The video area
is black (no Media3 in tests); guide data is generated around the real time, so comparisons allow 2 % changed pixels.

**Pixel 6 (Android 17 / API 37, gesture navigation), debug build `com.riyadm.tellybari.debug`, live IPTV-org data**:
first launch (download 11 423 channels → first channel "NBC News NOW" played, first frame 2.4 s); inline controls;
fullscreen via button (rotates to landscape, bars hidden, cutout-safe controls) and back (portrait, playback
uninterrupted); swipe up / swipe down zapping; slide-in channel panel; options sheet over fullscreen; brightness edge
gesture; auto picture-in-picture on Home, PiP next-channel button (media session), expand back, close PiP → stream
stops; Channels tab, search ("news"), filters; favorites add (star), Edit order / Move down, long-press drag on the
handle (persisted across restart); long-press actions sheet, custom number dialog, hide + "show again" from Settings;
Guide grid with real EPG, horizontal drag, programme sheet, Remind me with the Android 13+ notification permission
prompt at that moment (reminder then cancelled); now/next sheet; Audio / Subtitles / Picture size / Sleep timer (set,
shown, cancelled) / Channel info sheets; More, settings pages; Simple Mode on/off; app language বাংলা and back;
parental PIN set → News locked → tuning a news channel asks for the PIN (wrong PIN message, then correct PIN plays) →
PIN removed; "Ask before exiting" dialog; backup and restore pickers opened (cancelled — no file written to the phone);
airplane mode on (plain "No internet" overlay) and off (automatic recovery to playing); app restart resumes the last
channel; landscape rail layouts for Channels and Guide (rotation locked temporarily with `wm user-rotation` and
restored). Every device setting changed for a test was restored afterwards.

**Not tested on a device**: TalkBack itself (labels checked through `uiautomator dump` only); the volume gesture (to
avoid changing the owner's volume); writing/reading an actual backup file; tablets (Robolectric only); Android 8–11
(the `onUserLeaveHint` PiP path); multi-window; hardware keyboard / D-pad on a phone.

Screenshots from the Pixel 6 (status bar cropped): `docs/screenshots/mobile/`.
