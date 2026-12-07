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
                      FailedChannelPanel (error panel, Back strip, auto-skip countdown), PlaybackControls,
                      QuickActionsPanel, ChannelInfoDialog (+ exit confirmation), TvPlayerState.
sidebar/              ChannelSidebar (channel list + filter column), FilterColumn.
guide/                TvGuide (grid), GuideLayout (pure cell/cursor geometry, unit-tested).
home/                 TvHome (rows), TvBrowseScreen (one category / country / language).
search/               TvSearch.
settings/             TvSettings (two panes), SettingsSections (rows per section), SettingsDialogs (PIN, text entry,
                      confirmations, sources, restore list), Backup (document picker or Downloads via MediaStore).
components/           TvDialog, TvScreen, TvTextField (system keyboard on OK), DigitEntryDialog (PIN / numbers),
                      TvChannelRow, TvToast, KeyHints (non-focusable keycap + text hints: [OK] Try again), FocusMemory,
                      focus helpers, time formatting.
TvBrowseViewModel     Small TV-only ViewModel over repository interfaces: lists for Browse / pickers, favourite-group
                      membership and order.
```

The video surface (`VideoSurface` from `:core:ui`) is composed once at the bottom of `PlayerScreen` and never
recreated: overlays, dialogs and full-screen screens are drawn on top of it.

## Screens

| Screen | How to get there | What it does |
| --- | --- | --- |
| Start-up states | First launch / empty cache | Logo + "Getting your channels ready…" with real download progress; "Finding a channel that works… Trying channel x of y" with **Cancel**; No internet (auto-retry + **Try again**); Couldn't load (**Try again**); No channel responding (**Try again** / **Browse channels**). |
| Fullscreen player | Always the root | Live video; banner after every channel change; "Connecting… / Loading… / Trying another source… / Paused" pill; big digits with "Press OK to go" while typing a number (drawn above everything, also the error panel); optional playback-details overlay. |
| Failed channel | A channel's streams all fail | Calm panel with **no buttons**: channel (name on up to two lines), plain reason, and large key hints — each key drawn as a small keycap followed by plain text, never a pill: [OK] Try again, [▲][▼] Change channel, [◀] Channel list, [▶] Options (written for the viewer's own Left/Right mapping). The remote works exactly as in fullscreen. **Automatic skip** ("Going to the next channel in N…" + "Press any button to stay", 6 s, at most 5 skips in a row, continuing in the zap direction; any key cancels and then does its normal job): in Simple Mode for every failed channel; otherwise for a channel reached by changing channels (Up/Down, CH+/CH−, Page Up/Down, media next/previous, the controls' Previous/Next) while Settings › Playback › *Skip channels that don't work when changing channels* is on (default). A channel chosen directly (number, list, guide, favourites, search, resume) keeps the panel; pressing a key during the countdown makes the channel a choice. **Back** leaves a strip at the top left — "17  Channel not available · [OK] Try again · [▲][▼] Change channel · [◀] Channel list" — never a blank screen; OK there tries again. The list marks the channel "Not working right now" (no now-playing bars). |
| Channel banner | Every channel change, **Info** | Number, logo, name (up to two lines), LIVE, quality (decoded size when playing, else declared), geo-blocked / not 24/7 notes, "Showing: News" / "Showing: ★ Favorites" chip while Up/Down follow a filtered list, now + next with progress ("Program information unavailable" without guide data), clock; keycap remote hint on the first launch. On the first banner of the first three launches (Simple Mode off, a key mapped to Options) one more line: "Bigger and simpler: [▶] Options › Simple Mode" — it stays 10 s (also after the banner has gone) and never blocks. Bottom-aligned over a video scrim, never focusable; in Simple Mode the text sits on a solid strong scrim. |
| Channel sidebar | **Left** (default) | Channel list (the zapping lineup, 11k+ rows, lazy, keyed by id) with number, logo, name (a name that does not fit takes two lines; the "now" line then gives way), what is on now, favourite star, now-playing bars; every row the same height; rows fade out under the header and at the bottom instead of being sliced. A "[◀] Lists and search" hint at the left edge, the list name (up to two lines) with its channel count underneath, a **"Search channels" bar** above the rows (Back from any channel or Up from the first one focuses it; OK opens Search with the keyboard; Down returns to the channel that was focused; Back on it closes the list — footer "[Back] Close"), and a footer that follows the focused row: "[OK] Hold to add to Favorites" / "[OK] Hold to remove from Favorites", with the star focused "[OK] Add to / Remove from Favorites" (the row stays highlighted and its second line says the same); hidden while focus is in the Lists column. Removing a favourite says how to undo it ("Hold OK again to add it back"; inside Favorites, where the row leaves: "find it in All channels and hold OK"). When the focused row leaves the list focus moves to the row in its place; when the list becomes empty it moves to the Lists column (never nowhere). Channels whose streams recently failed are dimmed and say "Not working right now" (icon + text); the playing channel never shows now-playing bars when it failed. Opens on the playing channel (kept in view on 640 × 360 dp). **Left** in the list opens the filter column: Search channels / All / Favorites (+ groups) / Recently watched / Categories ▸ / Countries ▸ / Languages ▸. Choosing a filter changes the lineup (Up/Down then follows it); focus moves into the new list only once it has loaded. OK tunes and closes; long-press OK or the star beside the focused row toggles the favourite. CH+/CH− page the list. |
| Quick actions ("Options") | **Right** / **Menu** (default) | Add/Remove favourite, **Simple Mode** (On/Off written out; switches immediately), Settings, Last channel, Program guide, Audio, Subtitles (incl. Off), Picture size (live), Sleep timer (Off/15…120, remaining time), Channel info. With one audio track / no subtitles a single plain status row says so ("One audio track", "No subtitles"); both rows are left out while the channel is not playing. Simple Mode: favourite, Simple Mode, last channel, guide, sleep timer, settings. Always opens with a focused row (the remembered one, scrolled into view, else the first). Home stays reachable from Settings › General; Playback details moved to Settings › Advanced. |
| Playback controls | **OK** | Channel, now playing, Previous / Play-Pause / Next / Favourite / Info / Guide, focused button's name written out, and a legend of the bar's own keys: [◀][▶] Choose a button, [OK] Select, [Back] Close (while the bar is open Left/Right move between its buttons, so the fullscreen meanings are not shown). LIVE and Play/Pause only while the channel really plays; otherwise the middle button is **Try again**. Hides after 10 s (15 s in Simple Mode) without key presses (`Telly.timeouts`); for 1 s after it hid by itself the D-pad arrows do nothing, so a press meant for the bar never zaps or opens a panel. |
| Channel info | Quick actions / controls | Number, logo, country, languages, categories, declared quality, number of sources, notes ("Unavailable" when the playlist does not say). Actions: favourite, favourite groups (only when more than one group exists), custom channel number (keypad), hide, block. |
| Program guide | Quick actions, controls, Home, **Guide** key, remote mapping | Opens on the viewer's own channels — Favorites when there are any, else Recently watched, else the current list — at the playing channel ("Loading…" until that list has arrived). The header button (★ Favorites ▾) switches between Favorites, Recently watched, the current list and All channels. A summary above the grid spells out the focused programme (full title, time · channel, description; one scrolling line on 640 × 360 dp). Channel column + 30-minute time header + duration-sized cells + "now" line; Earlier / Now / Tomorrow / next two weekdays / Later wrap onto a second line instead of being cut. A focused empty row keeps a ring, not a bright full-width fill. Loads only visible rows (`setVisibleRows`) and fits the window to the screen width (`setWindowSpan`). OK on a live programme or an empty row tunes; on a past/future programme opens details with **Remind me** / **Watch**. |
| Home | Quick actions, Settings › General, start-up option | Continue watching + Live TV / Guide / Search / Settings tiles, Favorite channels, Recently watched, Browse by category / country / language. Never required. |
| Browse | A category/country/language card on Home | All channels of that filter in a two-column list; OK tunes with that filter as the lineup. |
| Search | Sidebar search bar, filter column › Search channels, **Search** key | Text field (system keyboard opens on entry), live results, keyboard Search moves to the first result, OK tunes. |
| Settings | Quick actions, remote mapping | Two panes; sections follow focus; Right/OK enters, Left/Back returns. General, **Accessibility** (Simple Mode, high contrast, reduce motion, large text — these three read "On · Included in Simple Mode" while Simple Mode is on —, longer info, ask before exiting, hide technical settings), Playback, Channels (refresh with status, interval, sort, hidden/blocked lists with unhide/unblock and what hiding / blocking does, hide-unavailable, favourite groups: new / rename / delete / change order), Appearance, Remote control (all mappings, Back behaviour), Program guide (on/off, update now, interval, sources, time zone), Parental controls (set / change / turn off PIN with keypad, locked categories; section unlocks with the PIN), Advanced (channel lists and guide sources with per-source status — Loading… / N channels / Could not be loaded / Last updated —, **Playback details** page, playback-details overlay switch, backup (the saved file is then named on the row), restore, clear image cache, restore defaults), About. Summaries wrap to 3 lines (4 and two-line titles on 640 dp, where the section list is slimmer and text-only). Turning the built-in list off and deleting any source ask first, with Cancel focused. Add list: the address shows a fixed "https://" in front, an address typed without it is saved as https://, Down from the address goes to Save. Advanced and technical playback rows are hidden in Simple Mode when "Hide technical settings" is on. |

## Remote key map

Fullscreen = nothing open. **The failed-channel panel is not an overlay**: it has no buttons and uses the fullscreen
keys (OK = Try again). "Overlay" = sidebar, quick actions or controls; "nothing playing" is a panel with two buttons.
The mapping lives in `TvKeyMapper` and is unit-tested (`TvKeyMapperTest`).

| Key | Fullscreen | Overlay open | Notes |
| --- | --- | --- | --- |
| D-pad Up / Down | Next / previous channel (swapped by *Swap Up and Down*); also on the failed-channel panel and the "nothing playing" panel | Sidebar, quick actions, controls: move focus, **never zap** | Acts on every KEY_DOWN incl. auto-repeat; the ViewModel debounces stream starts. **Simple Mode: once per physical press** (auto-repeat ignored), so a key held by a trembling hand cannot run through channels. |
| CH+ / CH− (`CHANNEL_UP/DOWN`, `PAGE_UP/DOWN`) | Next / previous (never swapped) | Controls, quick actions: zap. Sidebar: page the list. Dialogs: ignored | Simple Mode: once per press, as above. |
| D-pad Left | *Left button* setting (default: channel list); also on the failed-channel panel | Moves focus | Once per press; the rest of the press is swallowed (`KeyGate`). |
| D-pad Right | *Right button* setting (default: options); also on the failed-channel panel | Moves focus | Same. |
| Menu | *Menu button* setting (default: options); also on the failed-channel and "nothing playing" panels | Closes the overlay | |
| OK (`DPAD_CENTER`, `ENTER`, `NUMPAD_ENTER`) | Click (on KEY_UP): show/hide controls, or commit typed digits. **Failed channel and its Back strip: Try again** | Activates the focused item | |
| OK held | *Press and hold OK* setting (default: favourite) on the first auto-repeat (also on the failed-channel panel) | Item's long-press (favourite in lists) | Never also clicks; the stray KEY_UP is ignored. |
| 0–9 (row and keypad) | Number entry (big digits + "Press OK to go"; commits 3 s after the last digit / 5 s in Simple Mode, or OK); also over the failed-channel panel | Controls / "nothing playing": start number entry. Lists: ignored. PIN / number dialogs: type digits | If *Number buttons choose channels* is off they are not used. |
| Any key while "Going to the next channel in N…" | Cancels the automatic skip (the viewer stays: the channel counts as chosen), then does its usual job | Same | Simple Mode, or a channel reached by zapping with the skip setting on. |
| D-pad arrows within 1 s after the controls hid by themselves | Ignored | — | OK, digits, CH+/CH−, Menu still work. |
| Play/Pause, Play, Pause, headset hook | Toggle / resume / pause | Same | |
| Media next / previous | Next / previous channel | Same | |
| Info | Show the banner | Controls / error: show the banner | |
| Guide | Program guide | Program guide | Not delivered to apps on the Google TV emulator (see KNOWN_ISSUES). |
| Last channel | Previous channel | Same (not in the sidebar) | |
| Search | Search | Search | |
| Back | Close overlays first; failed-channel panel → the compact "Channel not available" strip; otherwise *Back button* setting (press twice / ask / exit). *Ask before exiting* always asks — **on by default on TV** (dialog opens on "Keep watching"; Back there = stay). On "Finding a channel": cancel the search | Closes the innermost thing (sub-page → panel → overlay; dialogs first) | Handled with `BackHandler`; KEYCODE_BACK is never consumed as a key. |
| Home, Power, Volume, Mute, Settings, Assistant | Never intercepted | Never intercepted | |

## Focus rules

- **One owner at a time.** In fullscreen — and on the failed-channel panel, which has nothing focusable — the player root
  (a focusable box) owns the remote. When an overlay, dialog or screen is shown, the root becomes non-focusable and the
  new surface requests its initial focus.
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
  presses, never when Compose re-assigns focus by itself. When the focused settings row disappears (a source deleted,
  the PIN rows replaced) Compose parks focus on a nearby section; Settings sends it back to the right pane unless the
  viewer pressed a direction key or Back/Left, and the section list scrolls only for Up/Down (it no longer jumps between
  sub-pages). Dialogs share one anchor (top-centre, a fixed distance below the safe area).
- **Lazy lists** use `listFocusPadding` so rings and scale are not clipped, and scroll the focused item into view. Every list
  that reaches the bottom of the screen ends with `tvSafeVertical` of content padding (the last row and its ring stay
  out of overscan) and fades (`scrollEdgeFade`, a plain gradient, no blur) at an edge where it can scroll further.
- **Rows that leave a list.** The channel list moves focus to the row that took the focused row's place, or to the
  Lists column when the list became empty (removing the last favourite inside Favorites); Settings' focus guardian
  does the same for its rows.
- **Activity re-creation** (changing the app language): the screen stack, the open overlay and its focus memory are
  saved; Settings comes back on General › App language with a "Language changed" toast.
- **One press, one action.** Click on KEY_UP, long press on the first repeat, `KeyGate` swallows the remaining repeats and
  the KEY_UP of a press that opened something (tv-material surfaces click on any KEY_UP, even one whose KEY_DOWN went
  elsewhere).

## Simple Mode, sizes and safe areas

- Simple Mode (theme: larger type, high contrast, reduced motion, stronger focus) also gives: favourites-first lineup
  (ViewModel), six quick actions, at least the *Wide* channel list and a wider Lists column, longer control/banner times
  (controls 15 s), hidden technical settings, one channel per press of a channel key, and the automatic skip of every
  failed channel after a visible 6-second countdown. It can be switched on and off from Options; the first banner of
  the first three launches points to it ("Bigger and simpler: [▶] Options › Simple Mode").
- Numbers use Latin digits in every language (Bengali included), so they match the remote and the keypad.
- Toasts are bottom-centre in large type on a solid outlined panel, so they never cover a screen title.
- All layout is in dp inside `Telly.spacing.tvSafeHorizontal/Vertical`. The 1080p (960 × 540 dp) and 720p-at-tvdpi
  canvases are identical; on a 640 × 360 dp canvas (1280 × 720 at 320 dpi) the channel list keeps at least 380 dp, the
  guide shows two half-hour slots and no header clock, the error panel drops its icon and explanation line, the
  controls darken the whole picture, and Settings uses a 240 dp text-only section list.

## Testing (what actually ran)

### TV review 2 fixes (2026-12-07, Google TV emulator `TellyBari_GoogleTV_1080p`, debug build, remote keys via `adb shell input keyevent`)
What ran and what was seen (screenshots in `docs/screenshots/tv/`, the new ones named in TEST_REPORT.md §2):
- Fresh install (`pm clear`): first banner with keycap hints and "Bigger and simpler: [▶] Options › Simple Mode";
  Back on live TV → "Exit TellyBari?" with *Keep watching* focused, Back → still watching; Settings › Accessibility
  shows *Ask before exiting* On.
- Controls: legend "[◀][▶] Choose a button · [OK] Select · [Back] Close"; still open ~9 s after OK, hidden by ~10.5 s;
  Right ~0.5 s after the hide did nothing, Right ~2 s later opened Options.
- Dead channel 17 (HTTP 404): typed "17" → panel, no countdown after 14 s; Back → strip with [OK] Try again; OK →
  logcat `retry: ch 17`. From 16, Up → countdown "Going to the next channel in 3…" → logcat `play: ch 18` 6 s later.
  Skip setting Off → Up onto 17 stayed on the panel (14 s); back On → 17 skipped to 18 again.
- Channel list: footer "Hold to remove from Favorites" on a favourite, "Hold to add…" on the next row, star focused →
  row highlighted, "Add to Favorites" on its second line and in the footer; in the Lists column no footer. In Favorites,
  holding OK on the only favourite → Lists column with *Favorites* focused, Down moved, toast "Removed from Favorites.
  To add it back, find it in All channels and hold OK.", text "Press and hold OK on a channel to add it."
- Options' last row (focus ring ~30 dp above the bottom edge); Settings › General "Open the home screen" fully visible;
  rows under titles fade.
- App language → বাংলা from Settings › General: the activity recreated, Settings came back on General with focus on
  App language and the toast "ভাষা বদলানো হয়েছে"; Down moved inside Settings; Back → Options on the Settings row.
  Bengali: PIN title "4 সংখ্যার একটি পিন বেছে নিন" with the subtitle "লক করা চ্যানেল ও অভিভাবক নিয়ন্ত্রণের জন্য",
  sections "প্রদর্শন" / "অ্যাপ সম্পর্কে", channel counts "0টি চ্যানেল" (Latin digits). Switched back to English the same way.
- Simple Mode: banner text on a solid scrim; "NBC Sports NOW" on two lines in the list; guide opened from Options with
  the ring on the current programme immediately, the list button's ring clear of the clock.
- Relaunches with Simple Mode off: the tip appeared on the first launch after `pm clear` and on the next two launches,
  not on the fourth. A relaunch with Simple Mode on was made, but the screenshots missed its banner, so "no tip in
  Simple Mode" is not verified on the emulator (it is a plain condition in PlayerScreen).
Not verified on the emulator: the 640 × 360 dp canvas and 720p tvdpi for these changes (Roborazzi only for 640 × 360),
the "Press the same button again" toast (a non-default button mapped to Favorite), CH+/CH− and media keys.

### Unit / Robolectric (JVM, this machine)
- `TvKeyMapperTest` — 34 tests (TV review 2 added: Back asks before exiting by default on TV and press-twice once
  the viewer turned it off, the Back strip's OK = Try again, arrows ignored right after the controls hid by themselves
  while OK / CH / digits / Menu still work, the guard never touching overlays). Earlier 30: zapping incl. auto-repeat and invert, CH keys, configurable buttons, OK click vs long
  press, stray KEY_UP, digits, media/system keys, overlays never zapping, Menu closing overlays, the failed-channel
  panel using the fullscreen keys (OK = Try again, Left/Right/Menu per settings, long press, digits, Info), the
  "nothing playing" panel, Simple Mode zapping once per press (D-pad and CH/Page keys, fullscreen, error, controls,
  panel) while normal mode keeps auto-repeat, `KeyGate`, Back policy.
- `UrlEntryTest` — 4 tests: the add-list address (scheme typed twice, scheme-less address saved as https://, empty and
  non-http input left for validation).
- `GuideLayoutTest` — 12 tests: cell building with gaps/overlaps/clipping, Left/Right moves and window shifts, time
  position across rows, slots that fit.
- `ChannelSidebarFocusTest` — 2 Robolectric Compose tests: removing the only favourite moves focus to the Lists column
  ("Favorites" focused); removing the focused row focuses the row in its place. Both fail without the fix.
- `TvNavigatorTest` — 2 tests: every route (incl. Browse filters) survives saving / restoring.
- `core:ui` `WatchViewModelTest` (auto-skip when zapping: direction, setting off / back on, direct choices, resume,
  staying after a key, bound, media-session skip, Simple Mode unchanged) and `ConfirmExitDefaultTest` (TV / phone
  defaults, an explicit choice kept, settings saved by older versions).
- `TvScreenshotTest` — 28 Roborazzi renders (TV review 2 added: banner with the Simple Mode tip, Simple Mode list
  with long names, empty Favorites opening on the Lists column, Bengali controls; earlier 24) with fixed sample data at 960 × 540 dp unless noted: banner ×4 (incl. Simple
  Mode and the "Showing: News" chip), start-up ×3, sidebar list / filter column / failing channels, quick actions
  (normal, one-track status rows, Simple Mode), controls (playing, failed channel with legend, 640 × 360 dp), channel
  info, home, failed-channel panel (normal, Simple Mode countdown, 640 × 360 dp, Bengali), Back strip with typed digits,
  digits over the panel. Baselines: `feature/tv/src/test/screenshots/` (`-Proborazzi.record=true` to rewrite,
  `-Proborazzi.verify=true` to compare; the brief's `-Proborazzi.test.record` is not the property this build reads).
- `./gradlew :feature:tv:lintDebug`: no issues; `:feature:tv:compileDebugKotlin`: no warnings.

### Elderly-friendliness pass (2026-12-07, Google TV emulator `TellyBari_GoogleTV_1080p`, remote keys via `adb shell input keyevent`)
Walked "Rahima's" journey on the real IPTV-org list: first launch (finding a channel → auto-play), Up zaps with the
banner, Left opens the list on the playing channel, ◀ Lists › Categories › News, OK tunes ("Showing: News" chip), Up
through News until channel 17 failed (HTTP 404): error panel; OK retried (logcat `retry: ch 17` → failed again); Left
opened the list with 17 marked "Not working right now"; Back → panel, Back → strip; OK on the strip → controls with
Try again and no LIVE/Pause; Up from the strip zapped. Right → Options; Simple Mode switched on from Options (focus
stayed on the row); OK on a dead channel → "Going to the next channel in 3…" → skipped to the next channel after 6 s
(logcat); on another dead channel Right during the countdown cancelled it (no skip after 9 s). Hold OK → "Added to
Favorites" (bottom toast). Guide from Options opened on Favorites at the playing row. 4-digit number typed at ~2.7 s
per digit tuned 1181 (logcat). Settings: Accessibility second, "On · Included in Simple Mode" rows; PIN set with the
keypad → focus on "Locked categories"; built-in list → Turn off → confirmation with Cancel focused; add list: Down from
the address → Save, "example.com/tv.m3u" saved as `https://example.com/tv.m3u` with "Could not be loaded", a typed
"https://…" not duplicated; delete → confirmation → focus stays on the list page; Playback details page; backup →
`Download/TellyBari-backup-….json` written on the row. 1280 × 720 at 320 dpi (`wm size`): error panel, controls,
channel list, Options, guide, Settings. Bengali: error panel, strip, Options, channel list, Settings.

Found and fixed during the pass: focus fell onto a settings section after deleting a source (next Down switched
section) and the section list scrolled by itself between sub-pages; typing "https://…" after a pre-filled scheme
garbled the address; the list header cut "All chann…"; after choosing News focus landed mid-list (old lineup still
loading); the guide showed "No channels here yet" while its list loaded, cut "Tomor…", lost Earlier/Later in Simple
Mode and had no focus cue on an empty row; at 640 × 360 dp the error panel lost two chips, the controls' top lines sat
on bright video, the list opened with the playing row out of view, the guide title was cut and Settings truncated most
rows; the Back strip collided with typed digits. Not verified on the emulator: 720p at tvdpi (213 dpi) — only
Roborazzi at 960 × 540 dp covers that canvas — and Bengali at 640 × 360 dp. After resetting `wm size` the emulator stopped
delivering D-pad arrows (Menu, digits, OK and Back still worked); a cold boot fixed it and arrows kept working through a
later activity restart (language change), so it is the emulator issue already listed in KNOWN_ISSUES.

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
