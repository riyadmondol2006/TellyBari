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
live/                         Live TV tab, current-channel card (Previous / Next; CardFit is pure + tested), quick
                              actions + their sheets
home/                         Home sections (HomeViewModel)
channels/                     Channels tab, channel row (not-working state), filter chips + pickers, actions sheet
favorites/                    Favorites tab, MobileFavoritesViewModel, Reorder (pure + tested), group editor
guide/                        touch program guide (Grid), GuideAgenda, ProgramSheet, GuideMath + GuideDefaults (tested)
more/                         More tab, every settings section, sources (Sources: pure + tested), diagnostics, About,
                              licences, backup/restore
common/                       MobileButton / MobileListItem / MobileErrorPanel (grow and wrap with large text),
                              ListScroll + KeepItemVisible (tested), RowPeek + fadeHorizontalEdges (scrolling rows that
                              show there is more; tested), sheets, dialogs, time formatting, URL redaction,
                              LatinDigits (numbers in 0–9 in every language; tested)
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
scale (labels never clip): navigation labels grow with the text size — system font size × the app's text size / Simple
Mode — up to **1.3×** their default size (`NAV_LABEL_MAX_SCALE`, compared on the size as drawn, since Android 14+ scales
large text non-linearly), keep at least 8 dp between neighbouring labels, shrink by at most 30 % to stay on one line
(`TextAutoSize`), and two-word labels ("Live TV", Bengali) may use a second line. The bottom bar keeps room for that
second line only when a two-word label really wraps in its item at its full capped size (`navLabelLines`, measured;
e.g. "লাইভ টিভি" on a 360 dp phone at 2.0): before review 4 it was sized for two lines at every large text size, about
20 dp that every tab lost (bar 101.7 → 80.7 dp at 2.0 on the 411 dp phone). Only these labels are capped (a five-item
bar has about 80 dp per label; at 2.0 "Channels Favorites" ran into each other); all other text keeps growing.
**Tablet rail** (both sides >= 600 dp): labels in the body size (15 sp at the default text size instead of the bar's
12 sp; capped at 1.3× = 19.5 sp; review 4: "too small to read"), and the rail is as wide as its longest label at that
size (`navRailWidthDp`: 88 dp at least, up to 160 dp, beyond which two-word labels wrap; 105.5 dp at 2.0, 113.5 dp in
Bengali Simple Mode at 2.0). A phone held sideways keeps the bar's label size; its rail also fits its longest label.
The mini player bar is sized from its two lines as drawn: the taller of "channel over status" and a channel name on two
lines (`miniBarHeightDp`; 72 dp either way at the default size, about 5 dp more than before at 2.0). When "1  Demo News 24"
does not fit on one line the name takes both lines and the line under it (programme, "Paused", "Connecting…") is left
out; a failed channel keeps its status line ("Not working right now", the skip countdown) under a one-line name
(`miniBarNameLines`; review 5: "1 Demo …" over "Cartoon Ti…" at 2.0 on a small phone). Content padding comes from the
geometry (status bar, cutouts, gesture handle); the keyboard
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

Portrait: player, then the **current channel card** (pinned: it does not scroll with the list), then one list with the
quick actions, the filter chips and the lineup. When the card does not fit (large text, small phones) it is stacked
instead: see below.

- **Card**: number, logo, name (up to 3 lines; a polite live region, so TalkBack says the new channel on every change —
  the banner on the video, which used to say it, is not shown while the card is), LIVE **only while the channel is
  playing** (not while it connects or loads again, and not when it failed: "LIVE" next to "Connecting…" or "Not
  working right now" contradicted the message; the TV does the same), quality (measured decoded size while playing,
  otherwise what the playlist declares; not in Simple Mode), now/next with time range, minutes left and progress, or
  "Program information unavailable". The time line is "Now · 5:30 PM – 6:30 PM · 58 min left" on one line when it fits,
  otherwise the minutes left go on a line of their own, held together by non-breaking spaces (`NowLine`; review 5: at
  2.0 it broke after the number, "· 50" / "min left", and on a small phone its second half sat cut under the list's
  edge). The logo is left out when the name would keep less room than a long word ("Documentary") needs
  (`cardShowsLogo`; very large text on a small phone), so the badges and the name each keep one line;
  playlist notes ("Not on air all day", "Not working right now" for a channel that failed); **"Showing: <filter>"**
  (`lineup_chip_label` + `filterLabel`) when the lineup is not All channels; and large labelled **◀ Previous / Next ▶**
  buttons (TalkBack: "Previous channel" / "Next channel") that go through the lineup.
- **Pinned** (when it fits): the card takes at most 55 % of the space under the player (70 % beside the lineup on wide
  windows, where only the quick actions are under it). The buttons never scroll away: a channel whose information is
  taller (a three-line name, notes) scrolls inside the card, the bottom edge fading out while there is more. They also
  do not jump between channels: the card keeps the space of a program block even when a channel has no guide data, and
  it never gets shorter while shown (found on the Pixel 6: a shorter card moved Next up, and a second tap landed on the
  list). A longer name or a note can still move them down a little.
- **Stacked** (large text, small phones): when a *typical* card (badges + one-line name, the time line as it wraps,
  title, progress, Next, "Showing", the buttons) is taller than that share (`CardFit`, heights measured with
  `TextMeasurer` in the current language), the information becomes the first item of the Live TV list (nothing is
  squeezed or cut: it scrolls with the quick actions, chips and lineup) and Previous / Next (plus Try again / Channel
  list for a failed channel at large text) are pinned at the bottom above the navigation, where they never move; the
  list's bottom edge fades while there is more. The list then opens at the top, on the information, and stays there on
  Previous / Next; once the viewer has scrolled into the lineup the playing row is followed as usual. When the
  top of the list shows no channel row (less than 32 dp of one — the information alone at 360 × 640 dp and 2.0, or with
  the quick actions and chips on that phone at 1.0–1.5, or Simple Mode's larger buttons at 1.5; before review 5 only the
  first case counted), a **"Channel list ⌄"** button appears under the list, above Previous / Next (TalkBack: "Scroll
  down to the channel list"): it scrolls to the playing channel with one row above it and disappears once more of the
  list is in view. Before, the list looked like it ended with the information (review 3: "the channel list
  disappears"). The decision
  depends on text size, language and window only — never on the channel — so the layout does not switch while
  zapping. In practice: stacked at system font size 2.0 on a 411 × 914 dp phone (English, Bengali, Simple Mode), on
  1280 × 800 dp tablets in landscape at 2.0, and on 360 × 640 dp phones at every size (there the old card cut its
  own information even at 1.0); pinned at 1.3 and 1.5 on the larger phone and at 1.0 everywhere else tested.
- **Previous / Next** are side by side with chevrons; without the chevrons when the words would not fit next to them at
  70 % size (Simple Mode at 2.0 on a small phone), and one above the other when even the words would not fit
  (`previousNextLayout`): never "Previo…".
- **Lineup position** (pinned card; a stacked card opens the list at the top, see above): the list opens scrolled to
  the playing channel (one row of context above it) and keeps that row visible after every channel change or filter
  change (`KeepItemVisible` / pure `ListScroll.keepVisible`, smallest scroll for a partly visible row, a jump for a far
  one; it also follows the list resizing for 1.5 s afterwards, e.g. when the card fills in program information). Rows
  the viewer scrolled to are left alone otherwise.
- **Quick actions** (Simple Mode: see below): Favorite, Program guide (now/next sheet with "Open the
  full program guide"), Audio, Subtitles (one-line status when there is nothing to choose: "One audio track" /
  "No subtitles"), Picture size, Sleep timer, Channel info, Last channel, and a **Simple Mode** switch tile (On/Off as
  text and as a switch state). Tiles get wider with the text so labels wrap between words; their width is then adjusted
  (`RowPeek.tileWidth`, at most 5 % narrower) so the last tile on screen is cut through its middle (30–65 % visible),
  never exactly at the screen edge, and the row fades out at its edges while it can scroll (review 4: the second tile
  ended at the edge at 2.0 and nothing said there were more). Tiles of one row are equally tall. From a text scale of
  **1.75** (system font size × the app's text size: system font size 1.8 and 2.0; Simple Mode's 1.15 at system font
  size 1.5 makes 1.73, not compact) the tiles are **compact**: icon, label and
  On/Off on one line, as wide as they need, at least 56 dp tall instead of 130 dp at 2.0 — with the lower bottom bar,
  the Live TV list at 2.0 on a 411 × 914 dp phone shows one whole channel row and the next one's name under the
  unchanged channel information (review 4: "about one channel row").
- Wide windows (tablet / large landscape): player + card + quick actions on the left, lineup on the right.

### Simple Mode on phones and tablets (review 5)

Review 5 found phone Simple Mode "hardly bigger or simpler" than the normal Live TV (`live_tv_simple_mode_phone` next
to `live_tv_phone`): the theme's 1.15× text, one or two tiles fewer, and the same sideways-scrolling tile and chip rows,
which hide actions from older viewers. Decision (in line with the TV's Simple Mode: bigger text, fewer choices,
favourites, no technical clutter; nothing a Simple Mode viewer needs is more than one tap away):

| | Normal | Simple Mode |
| --- | --- | --- |
| Quick actions | 9 tiles in a row that scrolls sideways | **4 large buttons, two rows of two, never scrolling**: Add to / Remove from Favorites, Program guide, Sleep timer (minutes left), Simple Mode On/Off (so a helper can find it). Icon beside the label in the bold body size; the label goes under the icon when a word would not fit beside it (2.0). At least 64 dp tall |
| Left out of the tiles | — | Subtitles, Channel info, Last channel: one tap away in the video's Options (⋮), which Simple Mode keeps. Audio, Picture size, Playback details: not offered (as before) |
| List choice (Live TV, fullscreen channel panel, guide) | chips All channels / Favorites / Recently watched / (Categories) / Countries / Languages, scrolling sideways | **two large buttons, ★ Favorites and All channels**, side by side (56 dp+, labels wrap). A list chosen elsewhere (Recently watched, a country, a language, a category) shows as a third, selected button that opens its picker. The Channels tab keeps every chip for browsing |
| Card text | name headline, time lines caption, title bold body | one step larger: name display, time lines body, title title — **only while the card still fits pinned with it** (`cardTextFor`; at system font size 1.5 the larger card would have been stacked and pushed the channel list out of view) |
| Badges | LIVE, quality ("1080p") | LIVE only; no quality on the card or the fullscreen banner (Channel info still says it) |
| Channel rows (Live TV, Channels, Favorites, panel) | name rowTitle, now caption, 44 dp logo, 56 dp rows | name title, now body, 52 dp logo, 72 dp rows (`channelRowText`) |
| Guide | Grid at small text | Agenda (as before) with titles in the title size and subtitles in the body size; Grid titles in the title size |

"One step larger" (`simpleModeLarger`) applies up to system font size 1.5 (text scale < 1.75); above that the text is
already as large as the layouts hold. Trade-off: on a 411 × 914 dp phone at 1.0 the larger card and the four buttons
leave about one channel row in view under them at first (before: about two); the list scrolls vertically, the playing
channel's row is kept in view as before, and at larger text sizes "Channel list ⌄" jumps to the channels.
Shared rules are unchanged by this module: favourites first and the Up/Down list come from `WatchViewModel`.

### Player overlays

- **Tap** shows controls (auto-hide after 4 s, 8 s in Simple Mode; not while paused or failed).
  Inline: LIVE (only while the channel plays), sleep-timer minutes, PiP, options, previous / play-pause / next, full
  screen.
  Fullscreen: back, number + name + current programme, favorite, PiP, options, previous / play-pause / next,
  "Channels" (slide-in panel), exit full screen.
- **Channel banner** on every channel change (number, logo, name in up to two lines, LIVE while playing, quality in
  fullscreen outside Simple Mode, now/next — the time after a title only when both fit on the line, never "Cartoon Time
  8:30 …"; the first-run touch hint) — only where the channel card is not on screen: fullscreen, and Live TV with the stacked
  information scrolled away. In portrait and beside the lineup the card under / next to the video already shows the
  same, so the video shows only the first-run hint (review 3: the channel appeared twice, and at 2.0 the strip cut the
  name to "Demo Ne…").
- **Status**: "Connecting…" / "Trying another source…" / "Loading…" pill; "Paused" pill.
- **Failure**: plain-language `Labels.failureMessage` + **Try again** / **Next channel** / **Channel list** (fullscreen:
  stacked large buttons, Channel list opens the slide-in panel; inline: a compact version, Channel list opens the
  Channels tab). With large text the small inline video only shows "Channel not available" and the countdown; Try again
  and Channel list then appear in the channel card above Previous / Next. While a channel has failed, tapping the video
  shows the top/bottom controls but not the previous/pause/next row (it would cover the panel's buttons). Fullscreen on a
  phone held sideways with large text: the icon sits next to the title and the three buttons share one or two rows
  (stacked, "Channel list" was cut at 2.0).
  Network loss recovers automatically (WatchViewModel).
- **Simple Mode automatic skip** (WatchViewModel `autoSkipAt`, 6 s, at most 5 in a row): "Going to the next channel in
  N…" + "Tap to stay" on the video (and the countdown in the mini player on other tabs). **Any touch anywhere in the
  app** cancels it (`vm.cancelAutoSkip()`, observed at the root in the Initial pointer pass, so the touch still does
  what it touched).
  Outside Simple Mode the same countdown runs when a dead channel was reached by swiping or Previous / Next
  (More › Settings › Playback › "Skip channels that don't work when changing channels", on by default; shown on and
  "Included in Simple Mode" while Simple Mode is on). A channel picked from a list, the guide or by number keeps the
  "not working" panel (DECISIONS D24).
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
| Swipe up / down | video (middle 40 % when brightness/volume is on) | "Swipe up or down" (`AppSettings.upDownSwipe()`): **Change channel** (default; up = next, down = previous), **Channel list and guide** (up = list, down = guide) or **Nothing** |
| Swipe left / right | whole video | "Swipe left or right" (`swipeLeftRight`): **Nothing** (default) or **Change channel** (left = next, right = previous, like turning a page) |
| Vertical drag on the left / right edge = brightness / volume | fullscreen only, outer 30 % each | `brightnessVolumeGestures` (off by default) |
| Swipe right from the left edge = channel panel | fullscreen | always in fullscreen, also with left/right on |

- **Channel list and guide** open what each layout already has: in fullscreen the slide-in panel and the "Program guide"
  sheet over the picture, otherwise (portrait, tablet) the Channels and Guide tabs. Back returns to the picture.
- `gesturesEnabled = false` turns all of them off except tap. `swipeToZap` is the older on/off switch: it only counts
  until the viewer chooses (`upDownSwipe()`), and nothing writes it any more.
- **System first**: touches that start inside the system gesture insets (Back edges, home handle, status bar; counted
  only where the video really reaches that window edge) have no job, and a touch the system takes over halfway does
  nothing.
- **One touch does one thing**: the direction is fixed once it is clear; a diagonal drag, a second finger, or a swipe
  that turns or comes back does nothing. A swipe is never a tap as well, also when it has no job; a small slip of the
  finger in a direction without an assigned gesture still counts as a tap.
- Nothing reacts while the channel panel, a sheet, a dialog, the start-up screen or picture-in-picture is up. Swipes
  change the channel through `WatchViewModel.zapNext/zapPrevious`, so the PIN, the skip countdown and the list rules are
  the same as for the buttons.
- Left and right are the ones on the screen; they are not mirrored for right-to-left languages.
- **TalkBack and switch access** cannot swipe on the video: the picture is an element of its own ("Live picture: name")
  that shows the controls when activated and has the actions Next channel, Previous channel, Channel list and Program
  guide, whatever the gesture settings say.
- The first-run hint on the video and the "Skip channels that don't work" explanation follow the choices
  (`GestureTexts`).

Brightness is a window attribute (reset when leaving fullscreen); volume uses `AudioManager` on the music stream. No
permissions. Classification is pure and unit-tested (`GestureMath`).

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
  All channels, Favorites (group picker when there are several groups), Recently watched, Categories / Countries /
  Languages pickers with channel counts and search; choosing a filter is also what next/previous goes through
  (DECISIONS D6). The Categories chip and picker exist only while Settings › Channels › *Channel categories* is on (off
  by default, D42; the 16 curated categories in display order, General last, then any other id of a user's list); the
  same goes for Home's "Browse by category" and the categories line of channel info. Every chip row (Live TV, Channels, Guide, the fullscreen panel) fades out at an edge while more can be
  scrolled to that side and is cut through a chip: the first chip says **"All"** instead of "All channels" when the long
  label would leave only a sliver of the next chip (or a whole chip ending at the edge) and the short one cuts more
  clearly (`RowPeek.cutScore` / `preferShortFirst`, from the measured chip widths; at 2.0 on the 411 dp phone it is
  "All" in English, at 1.0–1.5 "All channels", and Bengali at 2.0 keeps "সব চ্যানেল", which already cuts clearly; review 4: only 18 dp of "Recently watched" showed at 2.0).
  `LazyColumn` keyed by channel id; now-playing titles are queried only for the rows on screen. Row: number, logo,
  name (wraps to 2 lines, 3 at very large text), now playing, favorite star toggle, now-playing bars. With very large
  text in a narrow list the logo is left out (`ChannelRowsFitting`, decided once per list from its width: the name must
  keep room for a long word such as "Documentary"), so names do not break inside words ("Dem-o"); Live TV lineup,
  Channels, Favorites and the fullscreen panel. "Not working right now" may take 3 lines at very large text. A channel that is
  not working (`isTemporarilyUnavailable`, or the tuned channel whose playback just failed — `LocalFailedChannelId`) is
  dimmed, labelled "Not working right now" with a warning icon, and never shows the now-playing bars. Tap = watch (and go to Live TV), long-press (or the
  TalkBack action "Channel options") = actions sheet: Watch, favorite, add to favorite groups, channel number (custom
  or automatic), hide, block, channel info. Phone held sideways: search and filters share one row.
- **Favorites**: groups as chips (+ New group), the selected group in the user's order. Header: "Edit order" and the
  groups button move under the title when they do not fit beside it (large text on a small phone). Reorder by pressing and
  holding the drag handle, or "Edit order" (Move up / Move down / Remove buttons). Every row also exposes Move up /
  Move down / Remove as TalkBack custom actions, and a spoken "Moved to position n". Optimistic local order, persisted
  through `FavoritesRepository.reorder`. Group management: create, rename, delete (the built-in group cannot be deleted).
- **Guide**, two layouts with a **Grid / Agenda** toggle in the header (the choice is kept for the session):
  - **Grid**: channel column + horizontally scrolling 30-minute timeline (drag/fling), blocks sized by duration, now
    line, LIVE marker, reminder bell, sticky titles, "Program information unavailable" rows; Earlier / Now / Later
    buttons (accessible alternatives to dragging). Text in list sizes (review 5: titles were 13 sp, times 12 sp):
    programme titles 16 sp (rowTitle; title size in Simple Mode), programme times, the time ruler and "Program
    information unavailable" 15 sp (body), channel names 15 sp bold; channel column 112 dp (132 in Simple Mode). Rows
    are as tall as a time line plus two title lines and as the channel column (about 90 dp at the default size, 72
    before); from a text scale of 1.5 the column leaves out the logo and gives the name three lines (at 2.0 "9 Demo
    Bangla Drama" and "Program information unavailable" are whole). The channel column and the 30-minute width grow
    with the text size. Only visible rows load programmes (`GuideViewModel.setVisibleRows`); the ViewModel's 6-hour
    window is recentred as you scroll. Fixed on the Pixel 6: a long programme that started before the visible time
    (e.g. 16:00–18:00 at 17:24) was squeezed to the lane width and pushed out of view; blocks now keep their width.
  - **Agenda** (`GuideAgenda`): one channel's programmes for one day, top to bottom — time range, LIVE / "Ended" /
    reminder as text, wrapping title and subtitle, and a visible "Details" action (the row opens the details sheet).
    ◀ / ▶ change the channel, tapping the channel opens a searchable picker. Starts on the playing channel and scrolls
    to the programme on air, the list starting at a whole row (`KeepItemVisible(snap = true)`; the row itself at the
    top when it and the one before do not fit together). Reads `EpgRepository.observePrograms` for that one channel
    and day. Large text in a short window (the fixed header would take more than 40 % of the guide's height, e.g. a
    360 × 640 dp phone at 2.0): the guide header and the channel row scroll with the programmes instead of leaving the
    list a sliver; the agenda still opens at the programme on air (scroll up for days, filters and the layout toggle).
  - **Default layout** (`GuideDefaults.defaultLayout`): Agenda in Simple Mode and when the text scale (system font size ×
    app text size) is at least 1.3, else Grid.
  - **Opens** (first time per session, `GuideDefaults.initialFilter`): on Favorites when there are favourites, else on
    Recently watched when it is not empty, else on the Live TV list; scrolled to the playing channel.
  - **Watching from the guide** keeps the list that swipes and Previous / Next go through when that list has the
    channel (or is All channels); otherwise it follows the guide's list and a snackbar says "Changing channels now goes
    through: …" (`WatchViewModel.tuneFromList` via `MobileNav.watchFromGuide`, the TV rule of D39; before 2026-12-08
    the guide's list always became that list).
  - Day chips (Today, Tomorrow, two more days with the full weekday name) and the same filter chips (Simple Mode: the
    ★ Favorites / All channels buttons). The days (in the
    grid preceded by Earlier / Now / Later) **wrap onto a second line** instead of scrolling off the screen (review 4:
    "Wec" for Wednesday at 2.0, and "Tomor" beside the time buttons even at 1.0); they have no calendar icon, so more fit
    on a line. Phone held sideways: one row (one day chip that opens the day picker, filters, time buttons, layout
    toggle); the filter chips stop short of the buttons and fade out at their end, so a cut chip never runs into "Grid". Tap a live programme in the grid = watch; tap
    a future/past one (or long-press any) = **details sheet** with Remind me / Cancel reminder and Watch. Setting or
    cancelling a reminder is confirmed **inside the sheet** ("Reminder set for <title>"), not in a snackbar under its
    scrim. On Android 13+ without the notification permission the sheet first says why it is needed
    (`reminder_permission_lead_in`) with **Continue** (then the system prompt) / **Not now**; if refused, a plain
    explanation is shown and no reminder is set. Programme guide off → a message with "Turn on".

## More / Settings

More: a **Simple Mode** switch first ("On — bigger text, fewer menus" / "Off — make TellyBari easier to use"), Home,
then General, Playback, Channels, Appearance, Accessibility, Touch gestures, Program guide, Parental controls, Advanced,
About. In Simple Mode with "Hide technical settings", Playback and Advanced are hidden (a note says
how to show them). Rows wrap their text (Bengali and large fonts never truncate).

| Section | Settings / actions |
| --- | --- |
| General | App language (System / English / বাংলা, applied by MainActivity), preferred country, preferred channel language, when TellyBari opens (+ channel picker for "chosen channel" / "chosen favorite"), which list next/previous goes through |
| Playback | Buffering, give-up timeout, automatic retries, picture size, preferred audio language, subtitles on/off + language, video decoding, channel-info duration |
| Channels | Update now (+ status: updating / last updated / failed), update interval, sort order, **Channel categories** ("Show lists such as News, Sports and Movies", off by default, D42), hide not-working channels, hidden channels (show again), blocked channels (unblock; needs the PIN when one is set), favorite groups |
| Appearance | Theme, text size, channel list width (used by the fullscreen panel), animations |
| Accessibility | Simple Mode, high contrast, reduce motion, large text (in Simple Mode shown on, locked and marked "Included in Simple Mode"), show channel info longer, ask before exiting, hide technical settings (Simple Mode) |
| Touch gestures | All gestures above ("Swipe up or down" and "Swipe left or right" open a list that explains each choice); picture-in-picture when leaving the app (only if the device supports PiP) |
| Program guide | Guide on/off, update now, interval, guide sources, time zone (device or any zone, searchable) |
| Parental controls | Set PIN (twice), change PIN (current, new, confirm), turn off (current PIN); locked categories (PIN first) |
| Advanced | Extra channel lists ("Add your own channel lists (M3U web addresses)"): status per list (Loading… / N channels / Could not be loaded, `Sources.status`), add (an address typed without http(s):// gets https://), enable, delete (asks "Delete this source?", Cancel is the default); turning the built-in IPTV-org list off asks first (Cancel default); guide sources add / enable / delete (same rules), playback details overlay, playback details page (log), back up / restore (Storage Access Framework, user-picked file, 5 MB read limit, nothing uploaded), clear image cache, restore defaults (confirmation) |
| About | Lockup, tagline, version (from the package), developer riyadm, GPL-3.0, IPTV-org attribution, privacy text, open-source libraries |

Not shown on mobile (see KNOWN_ISSUES.md): Remote control section (TV only), layout density, background channel check.

## Accessibility, Simple Mode, Bengali

- Every interactive element has text or a content description; toggles expose On/Off, chips and tabs expose
  selection; the zap banner name, errors and search counts are polite live regions; PIN errors are assertive.
- Touch targets >= 48 dp (chips, icon buttons, rows 56 dp+ — 72 dp in Simple Mode —, quick-action tiles 96 × 80 dp
  and wider with large text, compact tiles at least 56 dp tall, Simple Mode's action buttons 64 dp and list buttons
  56 dp).
- Large text (system font size 1.3–2.0 and the app's Extra large): buttons (`MobileButton`) and rows (`MobileListItem`)
  have a minimum height instead of a fixed one and wrap; one-word button labels shrink by at most 30 % rather than break
  inside the word; row explanations wrap to 6 lines (3 at the default size: "Block channel … Needs the PIN" was cut in
  the long-press sheet); sheet titles wrap to 4 lines; dialogs and start-up errors use the same buttons
  (`MobileErrorPanel`). Text is never capped except the navigation labels (1.3×). Where a layout cannot hold the text
  it changes shape instead of clipping: stacked Live TV card, Previous / Next without chevrons or stacked, logos left
  out of narrow channel rows, Favorites header actions on their own line, guide header scrolling with the agenda,
  Home tiles wider (and "Continue watching" with its Watch button under the name), compact fullscreen error panel,
  compact quick actions, guide days on two lines, "All" for "All channels", the card's minutes left on their own line
  and its logo left out, the banner's time left out whole, the mini player's name on two lines, guide grid names
  without logos on three lines, Simple Mode's action labels under their icons.
  Scrolling areas whose edge cuts content mid-line (pinned card information, stacked Live TV list) fade that edge so it
  reads as "more below". Every horizontally scrolling row — filter chips, quick actions, Favorites groups, Home channel
  rows, the guide layout toggle — fades out at the side where more can be scrolled to (`fadeHorizontalEdges`, an alpha
  mask, so it works on any background) and keeps part of the next item in view (`RowPeek`), since a fade over a sliver
  shows nothing.
- Long-press actions explain Hide and Block in plain words (`hide_channel_summary`, `block_channel_summary`).
- Simple Mode: theme gives bigger text / high contrast / reduced motion; on phones and tablets the UI adds one more step
  of text size on Live TV, channel rows and the guide, four large quick actions that never scroll, ★ Favorites / All
  channels as two buttons, no quality badges (see "Simple Mode on phones and tablets"), keeps controls visible longer
  and hides technical settings; the lineup starts in Favorites (WatchViewModel).
- All strings are in `strings.xml` (shared in `:core:ui`, mobile-only in `feature/mobile/src/main/res`) with Bengali
  translations; the brand stays "TellyBari" (D10).
- **Numbers are always 0–9**, in Bengali too (they match the channel numbers, the clock times and the remote).
  Android's `getString(id, args)` writes `%d` in the UI language ("আর ৩৬ মিনিট" next to "1:30 PM"), so every phone
  call site that puts a number into a sentence uses `common/LatinDigits.kt`: `latinStringResource` /
  `latinPluralStringResource` / `Resources.latinString` / `latinQuantityString` (the localized pattern and plural form
  from the resources, numbers formatted with `Locale.ROOT`; names and titles inserted unchanged) and `latinDigits` for
  platform text such as `DateUtils` "৫ মিনিট আগে". Used for minutes left, the skip countdown (video and mini player),
  sleep timer, brightness / volume percent, "Trying channel x of y", channel / source counts (search, pickers,
  settings, extra lists), seconds and hours choices, "Last updated …", "There is no channel n", "Moved to position n"
  and "Track n". Times and dates already used 0–9 (`java.time` formats with standard digits). A shared helper in
  `:core:ui` is planned; these private ones can be swapped for it one to one. Still in Bengali digits, outside this
  module: the update prompt's "Downloading… n%" (`:core:ui` `UpdatePrompt`) and the spoken-only descriptions
  "Channel n" / "n percent watched" (`:core:designsystem`).

## Testing (what actually ran)

**Review 5 (2026-12-08, Robolectric + Roborazzi only — not run on a phone or emulator):** fixes, each in its own commit
with only the baselines it changed (renders that differed only by the clock were left alone; every changed render was
compared pixel by pixel with a render of the unchanged code made just before):
- "58 min left" cut (`live_tv_small_phone_font20`, before → after in the same file): minutes left on their own line,
  logo left out on the small phone at 2.0, banner time left out whole. Re-recorded 15: `live_tv_small_phone_font20`,
  `live_tv_simple_mode_small_phone_font20`, `live_tv_bengali_small_phone_font20`, `live_tv_small_phone_font15`,
  `live_tv_phone_font20`, `live_tv_simple_mode_phone_font20`, `failed_channel_simple_mode_phone_font20`,
  `live_tv_bengali_phone_font20`, the sheets and dialogs over that card at 2.0 (`channel_info_sheet`, `now_next_sheet`,
  `sleep_sheet`, `exit_dialog`, `update_dialog` `_phone_font20`), `live_tv_small_phone_font20_channel_list` and
  `…_next_banner` (banner).
- Mini player (`channels_small_phone_font20`, `guide_small_phone_font20`: "1 Demo …" → "1 Demo / News 24"): 40 renders
  with the mini player at 1.3–2.0 and Simple Mode.
- Guide grid text (`guide_phone`, `guide_grid_phone_font20`); new `guide_grid_tablet_landscape` and
  `guide_grid_tablet_landscape_font20` (the tablet renders only covered the Agenda).
- "Channel list ⌄" when no channel is in view: `live_tv_small_phone`, `live_tv_small_phone_font13`,
  `live_tv_small_phone_font15`.
- Simple Mode (`live_tv_simple_mode_phone` before → after; normal: `live_tv_phone`): `live_tv_simple_mode_phone`
  (+ `_font15`, `_font20`, `_small_phone_font20`), `failed_channel_simple_mode_phone` (+ `_font20`, `_bengali_phone`),
  `live_tv_bengali_simple_mode_tablet_landscape_font20`; new `SimpleModePhoneTest` (8): no sideways-scrolling row and no
  quality badge on Live TV in Simple Mode (normal mode has both, so the check is not vacuous), Subtitles / Channel info
  / Last channel in Options, and renders `live_tv_simple_mode_phone_font13`, `live_tv_simple_mode_small_phone`,
  `live_tv_simple_mode_tablet_landscape`, `guide_simple_mode_phone`, `channels_simple_mode_phone`.
New JVM tests: `NowLineTest` (4), `MiniBarTest` (4), `CardFitTest` +1.

**Channel categories and the guide rule (2026-12-08, Robolectric only — not run on a phone):** `CategoriesPhoneTest`
(5): with the switch off (default) Home has "Browse by country" but no "Browse by category", Channels and Live TV have no
Categories chip and channel info no Categories line; with it on, all three are there and the picker
(`category_picker_phone`) lists News, Sports, Movies, Entertainment, Kids, Music, Documentary, Parliament & government,
Weather, then the demo list's own "Cooking"; picking channel 4 in the guide (opened on Favorites) keeps All channels as
the list (Live TV then lists 3, 4, 5 …; the test fails with the old `nav.watch`). Re-recorded on purpose:
`channel_info_sheet_phone_font20` (no categories line), `settings_channels_phone_font20` (the new switch), `home_phone`
(no category row). `bengali_numbersUseLatinDigits` now turns the switch on to open the category picker.

**JVM unit tests** — `./gradlew :feature:mobile:testDebugUnitTest` (81 JVM tests, all pass): `MobileGeometryTest` (12),
`GestureMathTest` (11), `GuideMathTest` (8), `CardFitTest` (8), `ListScrollTest` (7), `RowPeekTest` (7),
`GuideDefaultsTest` (5), `SourcesTest` (5), `NowLineTest` (4), `MiniBarTest` (4), `ReorderTest` (4), `LatinDigitsTest` (3),
`FormatTest` (2), `AutoSkipTest` (1). With the Robolectric classes below: 194 tests, all pass with
`-Proborazzi.verify=true` (2026-12-08, review 5).

**Robolectric + Roborazzi screenshot tests** — `MobileScreenshotTest` (40, pass, also with `-Proborazzi.verify=true`):
the real `MobileApp` (real ViewModels and layout) against a fake `AppGraph` with synthetic "Demo …" channels, at
411 × 914 dp: Live TV (normal, Simple Mode, Bengali, 1280 × 800 dp tablet landscape), Channels, Favorites, Guide, More,
Home, start-up loading, no working channel; **Bengali number check** (`bengali_numbersUseLatinDigits`: no text on Live
TV, the sleep timer sheet, the category picker, Settings › Channels and › Playback contains a Bengali digit; it first
checks that Android itself writes `%d` in Bengali digits there, so the check is not vacuous) and a failed channel in
Bengali with the countdown; **at system font scale 1.3 and 2.0** (`RuntimeEnvironment.setFontScale`):
Live TV, Live TV Simple Mode, Channels, Favorites, Guide (Agenda by default), Guide grid, More, no working channel,
Bengali Live TV, tablet landscape, phone landscape Channels and Guide; **at 1.5**: Live TV, Channels, Guide; plus a failed channel in Simple Mode with the
countdown (1.0 and 2.0; no LIVE badge may be on screen), the Agenda at 1.0, Accessibility in Simple Mode, Extra channel
lists with the three statuses
(1.3), and the reminder lead-in and in-sheet confirmation (whole-screen captures, sheets are separate windows).
`LargeTextScreenshotTest` (60, pass, also with `-Proborazzi.verify=true`; shared set-up in `ScreenshotHarness`) adds,
at font scale 2.0 unless noted: fullscreen controls (English, Bengali), the slide-in channel panel, a failed channel in
fullscreen (1.0 and 2.0); the options, sleep timer, now/next, channel info, long-press actions and program details
sheets (options also in Bengali); the exit, PIN and new-group dialogs; the shared **update prompt** (`UpdatePrompt` from
`:core:ui`, English, Bengali, phone sideways); every More › Settings page (General also in Bengali) and About; Home;
start-up loading; Favorites › Edit order; Simple Mode Live TV at 1.5; Bengali Live TV at 1.3 and 1.5 and Bengali
Channels, Favorites, Guide and More; a **small phone** (360 × 640 dp): Live TV at 1.0, 1.3, 1.5 and 2.0, Simple Mode,
Bengali, a failed channel, Channels, Guide, More, Favorites, and at 2.0 after "Channel list ⌄" and after a following
Next (banner on the video); a **portrait tablet** (800 × 1280 dp) at 2.0, the
landscape tablet at 1.5 and Bengali Simple Mode at 2.0, the tablet guide at 2.0 and the tablet guide grid at 1.0 and
2.0; Favorites and More with the phone held sideways. `SimpleModePhoneTest` (8) and `CategoriesPhoneTest` (5): see
above. Baselines in `feature/mobile/src/test/screenshots/`. The video area is black (no Media3 in tests); guide data is
generated around the real time, so comparisons allow 2 % changed pixels. Every PNG was looked at.

Review 3 (phone) re-recorded only the baselines its changes affect, each in the commit that changed it — Latin digits:
`live_tv_bengali_*` (6), `channels_bengali_phone_font20` ("10টি চ্যানেল"), new `failed_channel_simple_mode_bengali_phone`;
LIVE only while playing: `failed_channel_simple_mode_phone`, `failed_channel_simple_mode_bengali_phone`; banner not
repeated: 22 `live_tv_*`, `exit_dialog_phone_font20`, `update_dialog_phone_font20`, `update_dialog_bengali_phone_font20`;
"Channel list ⌄": `live_tv_small_phone_font20`, `live_tv_simple_mode_small_phone_font20`,
`live_tv_bengali_small_phone_font20`, new `live_tv_small_phone_font20_channel_list` and `…_next_banner`. Renders that
differed only by the clock were not re-recorded (the guide renders, `more_bengali_phone_font20`, whose baseline still
shows an older `:core:ui` Bengali label for Appearance, within the 2 % threshold). Robolectric only: nothing in this
pass ran on a phone or emulator.

Review 4 (phone) first re-rendered every screenshot at the unchanged code and compared it pixel by pixel with its
baseline, to find baselines that passed only because of the 2 % threshold. Five showed old text and were re-recorded
on their own: `more_phone`, `more_phone_font20` ("Accessibility" instead of "Easier to see and use"),
`more_bengali_phone_font20` (old Bengali Playback / Appearance labels, no "Accessibility" subtitle),
`options_sheet_bengali_phone_font20` (old Bengali "Playback details"), `settings_general_bengali_phone_font20` ("কিছু না"
instead of "নেই"). Every other difference was clock text or guide positions. Then each change re-recorded only the
baselines it changed, in its own commit (renders that differed only by the clock were put back): edge fades and
peeking tiles / "All" (59: every render with a chip or tile row on screen, including dialogs and sheets over them),
guide days wrapping (11: the guide renders whose header changed, and the sheets over them — re-recorded for the
header, not the clock), compact quick actions (10: Live TV at 2.0 / Simple Mode 2.0 / tablet 2.0 and the dialogs over
them), the lower bottom bar (53: every phone render at 1.3–2.0 with the bar), tablet rail labels (11: tablet and
sideways-phone renders). Before → after for the review's findings: `more_phone_font20` (stale label);
`live_tv_phone_font20`, `channels_phone_font20`, `guide_phone_font20` (chips, tiles, list rows at 2.0);
`guide_phone_font20`, `guide_grid_phone_font20`, `guide_phone` (days); `live_tv_tablet_landscape`,
`live_tv_tablet_landscape_font20`, `live_tv_bengali_simple_mode_tablet_landscape_font20` (rail). Robolectric only:
nothing in this pass ran on a phone or emulator.

**Pixel 6, elderly-friendliness pass (debug build `com.riyadm.tellybari.debug`, live IPTV-org data, system font size
left at 1.0)**: fresh install → first channel 1180 played with the lineup already scrolled to 1180 (1179 above);
Previous / Next repeatedly (the playing row stays visible; the card no longer shrinks so Next stays put — fixed after
the first run); a dead channel (1187) → Try again / Next channel / Channel list, card note and dimmed list row without
bars; Simple Mode switched on from the new switch in More; Try again on the dead channel → "Going to the next channel
in 4…" / "Tap to stay" → automatic skips 1187 → 1188 → 1189 (both dead), a tap on the video cancelled the countdown on
1189; relaunch resumed the last channel that played (1184), not the dead one; favourites added → Guide opened on
Favorites, Agenda (Simple Mode) on the playing channel at the live programme; Grid toggle (found and fixed the vanishing
long programme); Remind me → lead-in sentence → Continue → system prompt → Allow → "Reminder set for Morning News NOW"
in the sheet → Cancel reminder → "Reminder cancelled"; Accessibility shows the three "Included in Simple Mode" switches;
the Simple Mode tile in the quick actions switched Simple Mode off; "Showing: Favorites" on the card; with a failed
channel a tap on the video shows the controls without the transport row. The debug build was uninstalled afterwards
(the release build on the phone was not touched). Large system fonts were tested only with Robolectric (the phone's
font size was not changed).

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

Screenshots from the Pixel 6 (status bar cropped): `docs/screenshots/mobile/`. Taken in the elderly-friendliness pass:
`02_live_tv` (lineup opened at the playing channel, Previous / Next), `13_guide` (grid on Favorites), `14_guide_program_details`
(reminder confirmed in the sheet), `18_more` (Simple Mode switch first), `19_settings_accessibility` ("Included in Simple
Mode"), `25_simple_mode`, `28_live_tv_showing_favorites`, `29_failed_channel`, `30_simple_mode_auto_skip`,
`31_guide_agenda`, `32_reminder_permission_lead_in`. The others are from the first pass.
