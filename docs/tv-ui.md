# TellyBari on Android TV / Google TV (`:feature:tv`)

The 10-foot interface. Entry point: `TvApp()` (called by `MainActivity` inside `TellyBariTheme(settings, isTv = true)`).
Built with Compose + Compose for TV (`tv-material`) on top of the shared ViewModels in `:core:ui` and the components
in `:core:designsystem`. Everything works with D-pad + OK + Back; number, channel, media, Info, Guide and Menu keys
are used when the remote has them.

Screenshots from the real app on the Google TV emulator: [`docs/screenshots/tv/`](screenshots/tv/).

## Structure

```
TvApp.kt              Root: player at the bottom, full-screen screens on a tiny back stack, PIN prompt, toasts,
                      goodnight screen, event collection (watch / settings / guide), start destination.
nav/TvNavigator       Back stack of TvRoute (Home, Browse(filter), Guide, Settings, Search). Empty = live player.
input/TvKeyMapper     Pure key mapping (unit-tested): key code + phase + repeat + layer + settings -> action.
                      Also KeyGate (swallows the rest of a press that opened something) and TvBackPolicy.
player/               PlayerScreen (video surface + overlays + key/Back handling), ChannelBannerView, StartupScreens,
                      PlaybackControls, QuickActionsPanel, ChannelInfoDialog (+ exit confirmation), TvPlayerState.
sidebar/              ChannelSidebar (channel list + filter column), FilterColumn.
guide/                TvGuide (grid), GuideLayout (pure cell/cursor geometry, unit-tested).
home/                 TvHome (rows), TvBrowseScreen (one category / country / language).
search/               TvSearch.
settings/             TvSettings (two panes), SettingsSections (rows per section), SettingsDialogs (PIN, text entry,
                      confirmations, sources, restore list), Backup (document picker or Downloads via MediaStore).
components/           TvDialog, TvScreen, TvTextField (system keyboard on OK), DigitEntryDialog (PIN / numbers),
                      TvChannelRow, TvToast, FocusMemory, focus helpers, time formatting.
TvBrowseViewModel     Small TV-only ViewModel over repository interfaces: lists for Browse / pickers, favourite-group
                      membership and order.
```

The video surface (`VideoSurface` from `:core:ui`) is composed once at the bottom of `PlayerScreen` and never
recreated: overlays, dialogs and full-screen screens are drawn on top of it.

## Screens

| Screen | How to get there | What it does |
| --- | --- | --- |
| Start-up states | First launch / empty cache | Logo + "Getting your channels ready…" with real download progress; "Finding a channel that works… Trying channel x of y" with **Cancel**; No internet (auto-retry + **Try again**); Couldn't load (**Try again**); No channel responding (**Try again** / **Browse channels**). |
| Fullscreen player | Always the root | Live video; banner after every channel change; "Connecting… / Loading… / Trying another source… / Paused" pill; big digits while typing a number; error panel with **Try again** / **Next channel**; optional playback-details overlay. |
| Channel banner | Every channel change, **Info** | Number, logo, name, LIVE, quality (decoded size when playing, else declared), geo-blocked / not 24/7 notes, now + next with progress ("Program information unavailable" without guide data), clock; remote hint on the first launch. Bottom-aligned over a video scrim, never focusable. |
| Channel sidebar | **Left** (default) | Channel list (the zapping lineup, 11k+ rows, lazy, keyed by id) with number, logo, name (two lines when needed), what is on now, favourite star, now-playing bars. Opens on the playing channel. **Left** in the list opens the filter column: All / Favorites (+ groups) / Recently watched / Categories ▸ / Countries ▸ / Languages ▸ / Search. Choosing a filter changes the lineup (Up/Down then follows it). OK tunes and closes; long-press OK or the star beside the focused row toggles the favourite. CH+/CH− page the list. |
| Quick actions | **Right** / **Menu** (default) | Add/Remove favourite, Last channel, Program guide, Audio, Subtitles (incl. Off), Picture size (live), Sleep timer (Off/15…120, remaining time), Channel info, Home, Settings, Playback details. Single-track audio / no subtitles are shown as a disabled row with the explanation. Simple Mode: favourite, last channel, guide, sleep timer, settings. |
| Playback controls | **OK** | Channel, now playing, Previous / Play-Pause / Next / Favourite / Info / Guide, focused button's name written out. Hides after 5 s (10 s in Simple Mode) without key presses. |
| Channel info | Quick actions / controls | Number, logo, country, languages, categories, declared quality, number of sources, notes ("Unavailable" when the playlist does not say). Actions: favourite, favourite groups (only when more than one group exists), custom channel number (keypad), hide, block. |
| Program guide | Quick actions, controls, Home, **Guide** key, remote mapping | Channel column + 30-minute time header + duration-sized cells + "now" line; Earlier / Now / Tomorrow / next two weekdays / Later. Loads only visible rows (`setVisibleRows`) and fits the window to the screen width (`setWindowSpan`). OK on a live programme or an empty row tunes; on a past/future programme opens details with **Remind me** / **Watch**. |
| Home | Quick actions, Settings › General, start-up option | Continue watching + Live TV / Guide / Search / Settings tiles, Favorite channels, Recently watched, Browse by category / country / language. Never required. |
| Browse | A category/country/language card on Home | All channels of that filter in a two-column list; OK tunes with that filter as the lineup. |
| Search | Filter column › Search, **Search** key | Text field (system keyboard opens on entry), live results, keyboard Search moves to the first result, OK tunes. |
| Settings | Quick actions, remote mapping | Two panes; sections follow focus; Right/OK enters, Left/Back returns. General, Playback, Channels (refresh with status, interval, sort, hidden/blocked lists with unhide/unblock, hide-unavailable, favourite groups: new / rename / delete / change order), Appearance, Accessibility (Simple Mode, high contrast, reduce motion, large text, longer info, ask before exiting, hide technical settings), Remote control (all mappings, Back behaviour), Program guide (on/off, update now, interval, sources, time zone), Parental controls (set / change / turn off PIN with keypad, locked categories; section unlocks with the PIN), Advanced (channel lists, guide sources, playback details overlay, backup, restore, clear image cache, restore defaults), About (version, developer, licence, IPTV-org attribution, privacy, libraries). Advanced and technical playback rows are hidden in Simple Mode when "Hide technical settings" is on. |

## Remote key map

Fullscreen = nothing open. "Overlay" = sidebar, quick actions, controls or error panel. The mapping lives in
`TvKeyMapper` and is unit-tested (`TvKeyMapperTest`).

| Key | Fullscreen | Overlay open | Notes |
| --- | --- | --- | --- |
| D-pad Up / Down | Next / previous channel (swapped by *Swap Up and Down*) | Sidebar, quick actions, controls: move focus, **never zap**. Error panel: **next / previous channel** (its buttons sit side by side; Left/Right move between them) | Acts on every KEY_DOWN incl. auto-repeat; the ViewModel debounces stream starts. Error-panel zapping added after an emulator stress run found a 403 channel blocking Up/Down. |
| CH+ / CH− (`CHANNEL_UP/DOWN`, `PAGE_UP/DOWN`) | Next / previous (never swapped) | Controls, quick actions, error: zap. Sidebar: page the list. Dialogs: ignored | |
| D-pad Left | *Left button* setting (default: channel list) | Moves focus | Once per press; the rest of the press is swallowed (`KeyGate`). |
| D-pad Right | *Right button* setting (default: options) | Moves focus | Same. |
| Menu | *Menu button* setting (default: options) | Closes the overlay (error panel: opens the setting) | |
| OK (`DPAD_CENTER`, `ENTER`, `NUMPAD_ENTER`) | Click (on KEY_UP): show/hide controls, or commit typed digits | Activates the focused item | |
| OK held | *Press and hold OK* setting (default: favourite) on the first auto-repeat | Item's long-press (favourite in lists) | Never also clicks; the stray KEY_UP is ignored. |
| 0–9 (row and keypad) | Number entry (big digits; commits after 1.6 s / 2.8 s in Simple Mode, or OK) | Controls / error: start number entry. Lists: ignored. PIN / number dialogs: type digits | If *Number buttons choose channels* is off they are not used. |
| Play/Pause, Play, Pause, headset hook | Toggle / resume / pause | Same | |
| Media next / previous | Next / previous channel | Same | |
| Info | Show the banner | Controls / error: show the banner | |
| Guide | Program guide | Program guide | Not delivered to apps on the Google TV emulator (see KNOWN_ISSUES). |
| Last channel | Previous channel | Same (not in the sidebar) | |
| Search | Search | Search | |
| Back | Close overlays first; otherwise *Back button* setting (press twice / ask / exit). *Ask before exiting* always asks. On "Finding a channel": cancel the search | Closes the innermost thing (sub-page → panel → overlay; dialogs first) | Handled with `BackHandler`; KEYCODE_BACK is never consumed as a key. |
| Home, Power, Volume, Mute, Settings, Assistant | Never intercepted | Never intercepted | |

## Focus rules

- **One owner at a time.** In fullscreen the player root (a focusable box) owns the remote. When an overlay, dialog or
  screen is shown, the root becomes non-focusable and the new surface requests its initial focus.
- **Containment without traps.** Overlays, dialogs and screens are focus groups that cancel *D-pad* exits only
  (`containFocus()`), so focus can never wander into the video layer or a hidden panel, while programmatic focus moves
  (a newly opened screen or dialog) always succeed. Back always leaves.
- **Overlays are not composed behind screens.** When Settings/Guide/Home/Search are open, the player's overlays leave
  composition (their focus memory lives in `TvPlayerState`), so focus cannot reach them.
- **Initial focus.** Sidebar: the playing channel (scrolled into view), or the last focused row when the channel has not
  changed. Quick actions: the last used row. Controls: the last used button (Play/Pause first). Guide: the playing
  channel at the current time. Settings: the selected section. Dialogs: their main (or safest) action — "Keep watching"
  in the exit dialog, "Cancel" in destructive confirmations.
- **Restoration.** Every full-screen destination keeps its saveable state (scroll, focused item via `FocusMemory`) while
  another screen is on top, so Back returns to the exact item (Home → Browse → Back lands on the same card; Guide → Back
  returns to the quick-actions row that opened it). Dialogs hand focus back to the opener *before* they close
  (`focusRestorer` groups), so nothing is ever left unfocused.
- **Moving focus never changes the channel.** Only OK tunes. Settings sections follow focus only for real Up/Down
  presses, never when Compose re-assigns focus by itself.
- **Lazy lists** use `listFocusPadding` so rings and scale are not clipped, and scroll the focused item into view.
- **One press, one action.** Click on KEY_UP, long press on the first repeat, `KeyGate` swallows the remaining repeats and
  the KEY_UP of a press that opened something (tv-material surfaces click on any KEY_UP, even one whose KEY_DOWN went
  elsewhere).

## Simple Mode, sizes and safe areas

- Simple Mode (theme: larger type, high contrast, reduced motion, stronger focus) also gives: favourites-first lineup
  (ViewModel), fewer quick actions, at least the *Wide* channel list, longer control/banner times, ask-before-exit if
  set, hidden technical settings.
- All layout is in dp inside `Telly.spacing.tvSafeHorizontal/Vertical`. The 1080p (960 × 540 dp) and 720p-at-tvdpi
  canvases are identical; on a 640 × 360 dp canvas (1280 × 720 at 320 dpi) the channel list keeps at least 320 dp and
  the guide shows two half-hour slots.

## Testing (what actually ran)

### Unit / Robolectric (JVM, this machine)
- `TvKeyMapperTest` — 25 tests: zapping incl. auto-repeat and invert, CH keys, configurable buttons, OK click vs long
  press, stray KEY_UP, digits, media/system keys, overlays never zapping, Menu closing overlays, `KeyGate`, Back policy.
- `GuideLayoutTest` — 12 tests: cell building with gaps/overlaps/clipping, Left/Right moves and window shifts, time
  position across rows, slots that fit.
- `TvScreenshotTest` — 12 Roborazzi renders (banner ×3 incl. Simple Mode, start-up ×3, sidebar list + filter column,
  quick actions, controls, channel info, home) with fixed sample data at 960 × 540 dp. Baselines:
  `feature/tv/src/test/screenshots/` (`-Proborazzi.record=true` to rewrite, `-Proborazzi.verify=true` to compare).
- `./gradlew :feature:tv:lintDebug`: no issues; `:feature:tv:compileDebugKotlin`: no warnings.

### Google TV emulator (API 36, `TellyBari_GoogleTV_1080p`, 1920 × 1080 @ 320 dpi, software rendering), remote keys only
Driven with `adb shell input keyevent` (and `--longpress`); text typed with `adb shell input text` into the system
keyboard. Real IPTV-org playlist (11,423 channels) and real XMLTV guide data.

Verified: first launch after `pm clear` (loading with progress → finding a channel → auto-play with banner and hint);
resume on relaunch; Up/Down zapping and 6 rapid presses; banner with real now/next; Info; numeric entry ("101" and
"6154"); OK → controls (Up/Down did not zap); long-press OK → favourite once; error panel (geo-blocked and broken
radio streams: Right to "Next channel", Back to fullscreen; Up/Down now zap there too, see key map); press-Back-twice hint; sidebar
(opens on the playing channel, Down moves without tuning, filter column, Categories › News, Recently watched, OK
tunes and closes); quick actions (sub-pages, Picture size live, Sleep timer, Back restores the row, Simple Mode list);
channel info (Back returns to "Channel info"); Settings (sections follow focus, sub-pages, Parental: set PIN with
remote digits, lock News, PIN prompt on a News channel with a wrong then right PIN); backup to Downloads and restore
from it; Home (rows, Browse by country, Back restores the focused card); Guide (initial focus, Right across programmes
and window shift, Up to "Now", details dialog, Remind me / Cancel reminder, Back restores the grid); Search (keyboard
opens, live results, keyboard Search → first result, OK tunes); HOME then relaunch (playback stopped in the
background, resumed); SLEEP / WAKEUP; app language → বাংলা and back; Simple Mode; 1280 × 720 at 213 dpi and at 320 dpi.

Defects found on the emulator and fixed: D-pad events consumed by the player root blocked focus navigation in overlays;
Settings switched sections when Compose re-assigned focus after a sub-page opened; Back could not return to a scrolled
-away section; screens opened from an overlay got the wrong initial focus (containment cancelled programmatic focus
and the overlay stayed composed during its exit animation); the guide's details dialog was laid out off-screen;
focus after closing dialogs went to the first row; Home lost its focused card after Browse; the search field lost
the last typed character (sync race) and kept focus after the keyboard's Search; sleep-timer minutes over-counted by
one; Android TV's document-picker *stub* was taken for a real picker; narrow-canvas sidebar and banner squeezing.

Not tested: real Android TV / Google TV hardware and physical remotes (true key auto-repeat, CH+/CH−, Guide and Last
channel keys), TalkBack, the POST_NOTIFICATIONS request dialog (pre-granted on this image), a real document picker,
favourite-group editing and reordering, custom channel numbers, adding playlists / guide sources by URL, the sleep
timer running out, the playback-details overlay, 4K output, Android 8–12 TVs.
