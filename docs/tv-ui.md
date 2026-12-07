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
| Failed channel | A channel's streams all fail | Calm panel with **no buttons**: channel (name on up to two lines), plain reason, and large key hints in a two-by-two grid (`KeyHintGrid`) — each key drawn as a small keycap followed by plain text, never a pill: [OK] Try again, [▲][▼] Change channel over [◀] Channel list, [▶] Options (written for the viewer's own Left/Right mapping). [▲][▼] is left out only when there is no other channel at all (`WatchUiState.canChangeChannel`). The remote works exactly as in fullscreen. **Automatic skip** ("Going to the next channel in N…" + "Press any button to stay" on a plain panel — no focus-coloured outline, it is not a button — with a bar that empties over the 6 s, at most 5 skips in a row, continuing in the zap direction; the first press of any button, or Back, only cancels it — nothing else happens and the panel stays, D45; Android's volume / Home / power keys are not taken): in Simple Mode for every failed channel; otherwise for a channel reached by changing channels (Up/Down, CH+/CH−, Page Up/Down, media next/previous, the controls' Previous/Next) while Settings › Playback › *Skip channels that don't work when changing channels* is on (default). A channel chosen directly (number, list, guide, favourites, search, resume) keeps the panel; pressing a key during the countdown makes the channel a choice. **Back** leaves a strip at the top left — "17  Channel not available · [OK] Try again · [▲][▼] Change channel · [◀] Channel list" — never a blank screen; OK there tries again. The list marks the channel "Not working right now" (no now-playing bars). At Extra large text the icon and the explanation line are left out (the key hints say the same), so everything fits above the safe area. |
| Channel banner | Every channel change, **Info** | Number, logo, name (up to two lines), LIVE (only while the channel really plays — never while it connects or after it failed), quality (decoded size when playing, else declared; left out in Simple Mode, Channel info has it), geo-blocked / not 24/7 notes, "Showing: News" / "Showing: ★ Favorites" chip while Up/Down follow a filtered list (not while they go through all channels because that list cannot be used, see Simple Mode below), now + next with progress ("Program information unavailable" without guide data), clock; keycap remote hint on the first launch. On the first banner of the first three launches (Simple Mode off, a key mapped to Options) one more line: "Bigger and simpler: [▶] Options › Simple Mode" — it stays 10 s (also after the banner has gone) and never blocks. Bottom-aligned over a video scrim, never focusable; in Simple Mode the text sits on a solid strong scrim. |
| Channel sidebar | **Left** (default) | Channel list (the zapping lineup, 11k+ rows, lazy, keyed by id) with number, logo, name (a name that does not fit takes two lines; the "now" line then gives way), what is on now, favourite star, now-playing bars; every row the same height; rows fade out under the header and at the bottom instead of being sliced. The TellyBari logo with the "[◀] Lists and search" hint beside it (on the next line when it does not fit), then the list name (up to two lines) with its channel count on the same line when it fits — in a list of 20+ rows, only while a held key scrolls fast and 2 s after, the row instead ("Row 1,182 of 11,423"; Bengali "সারি 1,182 / 11,423"; never in Simple Mode, D34), a **"Search channels" bar** above the rows (Back from any channel or Up from the first one focuses it; OK opens Search with the keyboard; Down returns to the channel that was focused; Back on it closes the list — footer "[Back] Close"; Back from Search returns to the bar, or to the Lists column's "Search channels" when Search was opened there — `SidebarSearchOrigin`), and a footer that follows the focused row: "[OK] Hold to add to Favorites" / "[OK] Hold to remove from Favorites" and "[Back] Search" (two short hints, on one line when they fit), with the star focused "[OK] Add to / Remove from Favorites" and "[Back] Search" (the row stays highlighted and its second line says the same); hidden while focus is in the Lists column. Rows scroll whole (`WholeRows`): the first row always starts cleanly under the search bar. Removing a favourite says how to undo it ("Hold OK again to add it back"; inside Favorites, where the row leaves: "find it in All channels and hold OK"). When the focused row leaves the list focus moves to the row in its place; when the list becomes empty it moves to the Lists column (never nowhere) — also when Android first hands focus to the search bar, which it does on a TV (no touch mode) when the focused row disappears (TV review 5, A); the rest of the held OK that removed the favourite is swallowed, so it never acts on the row that takes its place. Channels whose streams recently failed are dimmed and say "Not working right now" (icon + text); the playing channel never shows now-playing bars when it failed. Opens on the playing channel (kept in view on 640 × 360 dp). **Left** in the list opens the filter column: Search channels / All / Favorites (+ groups) / Recently watched / Categories ▸ (only while Settings › Channels › *Channel categories* is on — off by default, D42; the 16 curated categories in display order, General last) / Countries ▸ / Languages ▸; a name that does not fit on those pages takes a second line ("Parliament & government"). The list opens on the Up/Down list. Choosing another list in the Lists column only shows it: Up/Down do not change until OK tunes one of its channels, then they follow that list and a message says so once ("Up/Down now goes through: News", D6); the list shown is kept while Search opened from it is on top. Focus moves into the new list only once it has loaded. The Lists column widens with the text size (30 % × the text scale, at least 38 % in Simple Mode, at most 45 %), its names take a second line when they do not fit, and its rows have room for the focus ring on both sides. OK tunes and closes; long-press OK or the star beside the focused row toggles the favourite. CH+/CH− page the list. A press of Up/Down moves exactly one row; **holding** it speeds up in bounded steps (`HeldKeyStep`: 4 rows per repeat after 0.7 s, 12 after 2 s, 30 after 4 s) and stops when the key is let go. Toasts appear beside the open list, never over its rows or footer. Takes at least 45 % of the width with Extra large text. |
| Quick actions ("Options") | **Right** / **Menu** (default) | Program guide, **Simple Mode** (On/Off written out; switches immediately), Settings, Last channel, Add/Remove favourite, Audio, Subtitles (incl. Off), Picture size (live), Sleep timer (Off/15…120, remaining time), Channel info. With one audio track / no subtitles a status line says so ("One audio track", "No subtitles") — drawn as information (smaller, dimmer text and icon, no row height or container), not focusable, so Down passes over it and OK never does nothing; both are left out while the channel is not playing. Simple Mode: guide, Simple Mode, last channel, favourite, sleep timer, settings. **Always opens on the first row** (`QuickActionsStart`, D33) — Program guide, which a stray OK cannot harm (TV review 5, F). Coming back from Settings or the Guide opened from here lands on the row that opened them. Rows scroll whole; 45 % of the width with Extra large text. Home stays reachable from Settings › General; Playback details moved to Settings › Advanced. |
| Playback controls | **OK** | Channel, now playing, Previous / Play-Pause / Next / Favourite / Info / Guide, focused button's name written out, and a legend of the bar's own keys: [◀][▶] Choose a button, [OK] Select, [Back] Close (while the bar is open Left/Right move between its buttons, so the fullscreen meanings are not shown). LIVE and Play/Pause only while the channel really plays; otherwise the middle button is **Try again**. **Opens on Play/Pause in Simple Mode**; otherwise on the button last activated with OK this session — never on one merely moved over, never on Favorite (`ControlsStart`, D38). Hides after 10 s (15 s in Simple Mode) without key presses (`Telly.timeouts`); for 1 s after it hid by itself the D-pad arrows do nothing, so a press meant for the bar never zaps or opens a panel. |
| Channel info | Quick actions / controls | Number, logo, country, languages, categories (only while *Channel categories* is on), declared quality, number of sources, notes ("Unavailable" when the playlist does not say). Actions: **Close** (first, and focused when the dialog opens, D47), favourite, favourite groups (only when more than one group exists), custom channel number (keypad), hide, block. |
| Program guide | Quick actions, controls, Home, **Guide** key, remote mapping | Opens on the viewer's own channels — Favorites when there are any, else Recently watched, else the current list — at the playing channel ("Loading…" until that list has arrived). The header button (★ Favorites ▾) switches between Favorites, Recently watched, the current list and All channels. A summary above the grid spells out the focused programme (full title, "day time – time · channel", one description line when the guide has descriptions; in the compact form — 640 × 360 dp, Simple Mode, Extra large — "time · title · channel", time first, on up to two lines under reduced motion, naming the day when it is not today: "Tomorrow 6:00 AM – 6:24 AM"). No header subtitle (the list button names the list). **Back in the grid** moves focus to "Now" and keeps the grid's position, **Back there closes the guide**, and Down from the day buttons or the list button returns to the same programme (D43); the corner above the channel column says "[Back] Days and lists" (grid) or "[Back] Close" (buttons). The grid shows **whole rows only**, sized from the type, ending above the safe area; the cursor stays a row above the last one on screen (D46): 4 rows at 1080p / 720p with Normal text and in Simple Mode, 3 at Extra large. A cell too narrow for its whole time range shows no time (the summary has it). For screen readers the grid's node says channel, programme and time or why nothing is known, and its click action is named "Watch" or "Program details". Every list opens on the playing channel — or, when the list does not contain it (a channel left out while it does not work), on the nearest number above it (`GuideLayout.startRow`). Channel column + 30-minute time header + duration-sized cells + "now" line; Earlier / Now / Tomorrow / next two weekdays / Later wrap onto a second line instead of being cut; **Simple Mode** shows only Earlier / Now / Tomorrow / Later on one row. The grid keeps room above its first row for the focused cell's ring. A focused empty row keeps a ring, not a bright full-width fill. Loads only visible rows (`setVisibleRows`) and fits the window to the screen width (`setWindowSpan`). OK on a live programme or an empty row tunes; on a past/future programme opens details with **Remind me** / **Watch**. Tuning keeps the Up/Down list when it has the channel; otherwise Up/Down follow the guide's list and a message says so once ("Up/Down now goes through: Favorites", D39). With **Extra large** text the guide uses the Simple Mode header (no weekday buttons, compact summary). |
| Home | Quick actions, Settings › General, start-up option | Continue watching + Live TV / Guide / Search / Settings tiles, Favorite channels, Recently watched, Browse by category (only while *Channel categories* is on) / country / language. Never required. |
| Browse | A category/country/language card on Home | All channels of that filter in a two-column list; OK tunes with that filter as the lineup. A category screen leaves the stack when *Channel categories* is turned off (also one restored after a re-creation). |
| Search | Sidebar search bar, filter column › Search channels, **Search** key | One-line instruction as the field's label ("Type a channel name or number", the size of the result rows), text field whose typed text is larger than the result rows (system keyboard opens on entry), live results (scrolling by whole rows) — while the keyboard is open the title row is hidden and rows are compact, so three results stay above the Google TV keyboard —, keyboard Search moves to the first result, OK tunes. Back on the keyboard closes it and ends typing (focus visibly on the field); one more Back leaves Search. Result numbers share one width, so the names line up. Results: number match, exact name, the query starting the name or any word of it, other word matches (country, category, tvg-id), contains; equal matches by channel number. |
| Settings | Quick actions, remote mapping | Two panes; sections follow focus; Right/OK enters, Left/Back returns; the section list scrolls by whole rows. Every section and sub-page has its own list and opens at its top (Back from a sub-page: with the row that opened it in view); an edge fades only while a row is really hidden beyond it (`rowEdgeFade`). General (**"Up/Down changes channels in"** shows the list Up/Down use right now with "When TellyBari starts: …" under it; choosing applies now and at start, D39), **Easier to see and use** ("Accessibility" written under it in the section list; Simple Mode with its full description, high contrast and reduce motion — these two read "On · Included in Simple Mode" while Simple Mode is on, and OK on them says "Simple Mode turns this on. Turn off Simple Mode to change it." —, **Text size: Normal / Large / Extra large** (also in Appearance; in Simple Mode only Large / Extra large, "Simple Mode uses at least Large", D40), longer info, ask before exiting, hide technical settings), Playback, Channels (refresh with status, interval, sort, **Channel categories** — "Show lists such as News, Sports and Movies", off by default; turning it off while a category is the Up/Down list goes back to All channels with "Channel categories are off — showing all channels" (D42) —, hidden/blocked lists with unhide/unblock and what hiding / blocking does, hide-unavailable, favourite groups: new / rename / delete / change order), Appearance, Remote control (all mappings, Back behaviour), Program guide (on/off, update now, interval, sources, time zone), Parental controls ("Set a PIN" says what it does; set / change / turn off PIN with keypad; locked categories — "None" when none; section unlocks with the PIN; the PIN dialogs say a forgotten PIN is removed only by clearing TellyBari's data in Android settings), Advanced (channel lists and guide sources with per-source status — Loading… / N channels / Could not be loaded / Last updated —, **Playback details** page, playback-details overlay switch, backup (the saved file is then named on the row), restore, clear image cache, restore defaults), About (the logo in the fixed title row; Check for updates keeps its result under the row: "Up to date · checked at 14:05" / "Could not check: no internet connection"; Bengali "নতুন কোনো হালনাগাদ নেই · …"). Summaries wrap to 3 lines (4 and two-line titles on 640 dp, where the section list is slimmer and text-only; one more with Extra large text; the skip-failed row 4). A choice row shows its value on its own line above its summary. Rows are spaced apart in Simple Mode and with larger text, and scroll whole. Turning the built-in list off and deleting any source ask first, with Cancel focused. Add list: the address shows a fixed "https://" in front, an address typed without it is saved as https://, Down from the address goes to Save. Advanced and technical playback rows are hidden in Simple Mode when "Hide technical settings" is on. |

## Remote key map

Fullscreen = nothing open. **The failed-channel panel is not an overlay**: it has no buttons and uses the fullscreen
keys (OK = Try again). "Overlay" = sidebar, quick actions or controls; "nothing playing" is a panel with two buttons.
The mapping lives in `TvKeyMapper` and is unit-tested (`TvKeyMapperTest`).

| Key | Fullscreen | Overlay open | Notes |
| --- | --- | --- | --- |
| D-pad Up / Down | Next / previous channel (swapped by *Swap Up and Down*); also on the failed-channel panel and the "nothing playing" panel. When the Up/Down list has fewer than two channels or none that works, all channels (said once) | Sidebar, quick actions, controls: move focus, **never zap**; held in the channel list: faster after a short hold | Acts on every KEY_DOWN incl. auto-repeat; the ViewModel debounces stream starts. **Simple Mode: once per physical press** (auto-repeat ignored), so a key held by a trembling hand cannot run through channels. |
| CH+ / CH− (`CHANNEL_UP/DOWN`, `PAGE_UP/DOWN`) | Next / previous (never swapped) | Controls, quick actions: zap. Sidebar: page the list. Dialogs: ignored | Simple Mode: once per press, as above. |
| D-pad Left | *Left button* setting (default: channel list); also on the failed-channel panel | Moves focus | Once per press; the rest of the press is swallowed (`KeyGate`). |
| D-pad Right | *Right button* setting (default: options); also on the failed-channel panel | Moves focus | Same. |
| Menu | *Menu button* setting (default: options); also on the failed-channel and "nothing playing" panels | Closes the overlay | |
| OK (`DPAD_CENTER`, `ENTER`, `NUMPAD_ENTER`) | Click (on KEY_UP): show/hide controls, or commit typed digits. **Failed channel and its Back strip: Try again** | Activates the focused item | |
| OK held | *Press and hold OK* setting (default: favourite) on the first auto-repeat (also on the failed-channel panel) | Item's long-press (favourite in lists) | Never also clicks; the stray KEY_UP is ignored. |
| 0–9 (row and keypad) | Number entry (big digits + "Press OK to go"; commits 3 s after the last digit / 5 s in Simple Mode, or OK); also over the failed-channel panel | Controls / "nothing playing": start number entry. Lists: ignored. PIN / number dialogs: type digits | If *Number buttons choose channels* is off they are not used. |
| Any key while "Going to the next channel in N…" | Only cancels the automatic skip (the viewer stays: the channel counts as chosen); the press does nothing else and the panel stays (D45). Back too. Volume / Home / power are not taken | With an overlay open (countdown not visible): cancels it, then does its usual job | Simple Mode, or a channel reached by zapping with the skip setting on. |
| D-pad arrows within 1 s after the controls hid by themselves | Ignored | — | OK, digits, CH+/CH−, Menu still work. |
| Play/Pause, Play, Pause, headset hook | Toggle / resume / pause | Same | |
| Media next / previous | Next / previous channel | Same | |
| Info | Show the banner | Controls / error: show the banner | |
| Guide | Program guide | Program guide | Not delivered to apps on the Google TV emulator (see KNOWN_ISSUES). |
| Last channel | Previous channel | Same (not in the sidebar) | |
| Search | Search | Search | |
| Back | Close overlays first; in the guide's grid: to its day and list buttons, then closes (D43); failed-channel panel → the compact "Channel not available" strip; otherwise *Back button* setting (press twice / ask / exit). *Ask before exiting* always asks — **on by default on TV** (dialog opens on "Keep watching"; Back there = stay). On "Finding a channel": cancel the search | Closes the innermost thing (sub-page → panel → overlay; dialogs first) | Handled with `BackHandler`; KEYCODE_BACK is never consumed as a key. |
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
  changed. Quick actions: always the first row (Program guide). Controls: Play/Pause in Simple Mode; otherwise the button last activated with OK
  this session, never Favorite (`ControlsStart`). Guide: the playing
  channel at the current time. Settings: the selected section. Dialogs: their main (or safest) action — "Keep watching"
  in the exit dialog (stacked above Exit; the arrows do nothing for 0.5 s after it opens), "Close" in Channel info,
  "Cancel" in destructive confirmations (D47).
- **Restoration.** Every full-screen destination keeps its saveable state (scroll, focused item via `FocusMemory`) while
  another screen is on top, so Back returns to the exact item (Home → Browse → Back lands on the same card; Guide → Back
  returns to the quick-actions row that opened it). Dialogs hand focus back to the opener *before* they close
  (`focusRestorer` groups), so nothing is ever left unfocused.
- **Moving focus never changes the channel.** Only OK tunes. Settings sections follow focus only for real Up/Down
  presses, never when Compose re-assigns focus by itself. When the focused settings row disappears (a source deleted,
  the PIN rows replaced) Compose parks focus on a nearby section; Settings sends it back to the right pane unless the
  viewer pressed a direction key or Back/Left, and the section list scrolls only for Up/Down (it no longer jumps between
  sub-pages). Dialogs share one anchor (top-centre, a fixed distance below the safe area).
- **Lazy lists** use `listFocusPadding` so rings and scale are not clipped, and scroll the focused item into view. The
  channel list, Options, Settings pages and Search results scroll by **whole rows** (`WholeRows`, D41): never a half row
  under their search bar or title; their top edge fades only while a row is cut, and a row still cut at the very end of a list is not drawn (D41). Every list
  that reaches the bottom of the screen ends with `tvSafeVertical` of content padding (the last row and its ring stay
  out of overscan) and fades (`scrollEdgeFade`, a plain gradient, no blur) at an edge where it can scroll further.
- **Rows that leave a list.** The channel list moves focus to the row that took the focused row's place, or to the
  Lists column when the list became empty (removing the last favourite inside Favorites); Settings' focus guardian
  does the same for its rows. On a TV (no touch mode) Android first hands focus to the first focusable thing — the
  channel list's search bar — when the focused row disappears; the list treats focus arriving there without a D-pad key,
  Back or a return from Search as parked and sends it on (TV review 5, A; `ChannelSidebarFocusTest` runs in non-touch
  mode).
- **Focus rings follow real focus.** A TV surface draws its ring from the focus system's own state as well as from its
  interactions, so one that takes focus in the frame it appears (Search's field after the keyboard closed) still shows
  it.
- **Activity re-creation** (changing the app language): the screen stack, the open overlay and its focus memory are
  saved; Settings comes back on General › App language with a "Language changed" toast.
- **One press, one action.** Click on KEY_UP, long press on the first repeat, `KeyGate` swallows the remaining repeats and
  the KEY_UP of a press that opened something (tv-material surfaces click on any KEY_UP, even one whose KEY_DOWN went
  elsewhere).

## Simple Mode, sizes and safe areas

- Simple Mode (theme: larger type, high contrast, reduced motion, stronger focus) also gives: favourites-first lineup
  (ViewModel; also for favourites added after Simple Mode was switched on, as soon as two of them work, said once:
  "Up/Down now goes through your favorites", unless the viewer chose another list meanwhile, D44; turning Simple Mode off
  returns to the list used before, unless the viewer chose another one meanwhile), no quality badge on the banner, six quick actions, at least the *Wide* channel list and a wider Lists column, longer control/banner times
  (controls 15 s), hidden technical settings, one channel per press of a channel key, and the automatic skip of every
  failed channel after a visible 6-second countdown. It can be switched on and off from Options; the first banner of
  the first three launches points to it ("Bigger and simpler: [▶] Options › Simple Mode").
- **Up/Down never do nothing** (TV review 3, H1; shared `WatchViewModel`): when the Up/Down list has fewer than two
  channels, or every channel in it is known not to work (including the one failing right now), Up/Down and the automatic
  skip go through all channels instead, with one plain message per list ("Your favorites are not playing — changing
  through all channels", "Not enough favorites to change between — …", and the same for other lists). Two or more
  working favourites keep favourites-only zapping. The list itself is not changed, so the favourites come back as soon
  as two of them work.
- Numbers use Latin digits in every language (Bengali included), so they match the remote and the keypad: every string
  with a number goes through `latinStringResource` / `latinPluralResource` (`:core:ui` `text/LatinDigits.kt`), not only
  through `ProvideLatinDigits`.
- Toasts are bottom-centre in large type on a solid outlined panel, so they never cover a screen title; while the
  channel list or Options is open they are centred in the space beside it (`TvToastState.reservedStart/End`).
- **Text size** (TV review 4, D40): Normal / Large / Extra large (1.0 / 1.15 / 1.3, `Telly.textScale`); Simple Mode uses
  at least Large; the larger wins. At Extra large the channel list and Options take 45 % of the width, the guide uses the
  compact header, the error panel drops its icon and explanation, dialogs scroll (focused button kept clear of the
  fade) and their buttons wrap, the PIN / number keypad sits beside the digits, settings summaries get one more line.
- All layout is in dp inside `Telly.spacing.tvSafeHorizontal/Vertical`. The 1080p (960 × 540 dp) and 720p-at-tvdpi
  canvases are identical; on a 640 × 360 dp canvas (1280 × 720 at 320 dpi) the channel list keeps at least 380 dp, the
  guide shows two half-hour slots and no header clock, the error panel drops its icon and explanation line, the
  controls darken the whole picture, and Settings uses a 240 dp text-only section list.

## Testing (what actually ran)

### TV review 5 fixes (2026-12-08, Google TV emulators `emulator-5554` 1080p and `emulator-5556` 720p low-end, debug build `1.0.218-debug` of `feature/tv-review5-fixes`)
Remote keys via `adb -s <serial> shell input keyevent` (`--longpress` for hold OK), text via `input text`, real IPTV-org
list, screenshots and `uiautomator dump` for focus and accessibility text. At the start of the run the 1080p emulator had
the known arrow fault (KNOWN_ISSUES; no key reached any app, also the system "Set up Google TV" screen;
`mInputShown=false`, focus on TellyBari's window); `adb reboot` fixed it.
- **A (1080p):** three favourites, Lists › Favorites; hold OK on the top row → focus on the row in its place; Down, hold
  OK on the bottom row → focus on the remaining row; hold OK on the last one → the Lists column with Favorites focused.
  The search bar never took focus and Search never opened.
- **E (1080p):** with Up/Down on All channels, Favorites only looked at, list closed, Up → 1181 (All channels), no
  "Showing" chip. Lists › Recently watched, OK on 1181 → "Up/Down now goes through: Recently watched" and the chip.
- **B (1080p):** Simple Mode switched on from Options (second row); in the channel list (still showing Recently watched)
  hold OK on two channels → "Up/Down now goes through your favorites" at the second; banner "Showing: ★ Favorites";
  Settings › General "Up/Down changes channels in · Favorites".
- **C (1080p):** guide on All channels, Down ×3 → cursor a row above the last; Back → "Now" focused, corner "[Back] Close";
  Down → the same programme, corner "[Back] Days and lists"; Back, Back → Options on Program guide.
- **D (1080p):** `uiautomator dump` in the guide: the focused grid node is clickable, described "1180 NBC News NOW: Meet
  the Press NOW, 3:00 AM – 4:00 AM"; the corner hint reads "Back: Days and lists". The action's label ("Watch") is not in
  the dump; TalkBack was not run.
- **F:** Options opens on Program guide, Simple Mode second, Add to Favorites after Last channel (1080p, 720p, normal and
  Simple Mode); Channel info from the controls opens on Close (720p).
- **G:** Lists column at Extra large + Simple Mode (1080p) and at Large in Simple Mode (720p): "Recently watched" whole,
  the focus ring clear on the right.
- **H:** guide rows: 1080p Normal 4 (were 2.75), 720p Normal 4, 1080p Simple Mode (Large) 4, 1080p Extra large + Simple
  Mode 3; the grid ends above the safe area; no sliver under the time header.
- **I (720p, Simple Mode):** NEW K.MOVIES "You Call It Passion" (1:33–3:40) in a narrow cell shows "Yo…" without a time;
  the summary reads "1:33 AM – 3:40 AM · You Call It Passion · 1192 NEW K.MOVIES". CH−/Page Down page by three rows.
- **J (1080p, Simple Mode):** the caret is dark on the light field while typing. The editable node's label was not read
  with a screen reader (set in code).
- **K (1080p, Simple Mode):** channel 17 (not working), Right during "Going to the next channel" → countdown gone, panel
  stays, Options did not open; 8 s later still on 17.
- **L / M:** exit dialog stacked, Keep watching focused; Down sent right after Back → still on Keep watching; Down a
  moment later → Exit focused and Keep watching outlined (1080p, high contrast). 720p: Right right after opening → nothing.
- **N (1080p):** header "All channels 11423 channels" at rest. The held-key case was not run on the emulator (`input
  keyevent` cannot hold a key; a Robolectric test holds Down and sees "Row … of 40").
- **L1 (1080p):** Search, OK on the field, type, Back → keyboard closed, field focused with its ring (fixed during the
  run: it was focused without a ring), Back → the channel list with the search bar focused.
- **L2:** OK on High contrast in Simple Mode → "Simple Mode turns this on. Turn off Simple Mode to change it."
- **L3:** Settings at Extra large and at Large in Simple Mode: rows whole while moving; at About (end of the list) the row
  that was sliced under the title is not drawn (fixed during the run).
- **L4:** "Set a PIN — Channels in the categories you lock ask for this 4-digit PIN"; PIN dialog with the forgotten-PIN
  line; after setting 1234, "Locked categories · None"; PIN turned off again.
- **L5:** Simple Mode banner without "1080p". **L7:** see D. **L8:** results "291 / 868 / 943 / 1527" with names aligned.
Not run on the emulator: L6 (categories off on these installs; `ChannelRepositoryTest` covers it), Bengali for the new
strings, 640 × 360 dp, TalkBack, a release build, real remotes.

Unit / Robolectric (JVM): `WatchViewModelTest` +5 (B ×4, E), `ChannelSidebarFocusTest` +4 (A ×3 in non-touch mode, which
fail without the fix; N), `GuideLayoutTest` +2 (H), `OpeningFocusTest` 6 (F ×3, M ×2, K), `ChannelRepositoryTest` +1
(L6). Roborazzi: 14 TV baselines re-recorded on purpose (Options ×5, Channel info ×3, Lists column ×4, exit dialog,
Simple Mode banner).

### Channel categories and Search Back (2026-12-08, Google TV emulator `emulator-5554`, debug build `1.0.205-debug` of `feature/channel-categories`)
Remote keys via `adb -s emulator-5554 shell input keyevent`; database pulled with `run-as … cat` and read with sqlite on
the host; real IPTV-org list (11,423 channels). Screenshots in `docs/screenshots/tv/` (names in TEST_REPORT.md §2).
- **Upgrade:** the earlier `1.0.181-debug` (no curated categories) imported the list (`20minutestv.fr` "general",
  `2x2.ru` "entertainment", `48hours.us@us` "series", 29 category ids). This build installed over it with `install -r`:
  ~10 s after the first start logcat showed a full download and `source 1 … Updated(itemCount=11423)`; the database then
  had exactly the 16 ids (general 3,885, news 1,105 …), `categories.version = 1:7794ae736250b2e6`, and those channels
  news / kids / documentary as in the asset (also `100news.ua`, `13emerue.fr`, `5diastv.py`).
- **Off by default:** Settings › Channels › "Channel categories" read Off; the Lists column had no Categories entry;
  channel info had no categories line; Home went from Recently watched straight to Browse by country.
- **On:** Categories ▸ appeared; the page listed News 1105, Sports 526, Movies 775, Series 442, Entertainment 1226, Kids
  491, Music, Documentary, Lifestyle, Education 198, Religious 910, Business 83, Shopping 79, Parliament & government 189
  (on two lines after a fix made during the run — it was cut to "Parliament & governm…"), Weather 20, General 3885 last.
  News chosen as the list; channel 2144 "20 Minutes TV" (IPTV-org: General) showed "Categories: News" in channel info.
- **Turned off while News was the Up/Down list** (Settings › General had shown "Up/Down changes channels in · News"):
  toast "Channel categories are off — showing all channels"; Down from 2144 → logcat `play: ch 2143 "20"`
  (entertainment, so All channels); the Lists column showed All channels without Categories; Settings › General then read
  "All channels".
- **Search Back:** Back on a channel → search bar, OK → Search with the keyboard; Back ×3 (keyboard, text field, screen)
  → the channel list with the search bar focused and "[Back] Close"; Down → the channel focused before. From the Lists
  column's "Search channels": Back ×3 → the Lists column with "Search channels" focused.
- **Fresh install** (`pm clear`): first launch imported once (`Updated(itemCount=11423)`), auto-played 1180, stored the
  same `categories.version`; `settings.json` had `showCategories: false`.
Not run on the emulator: Bengali, Simple Mode and Extra large with the new switch and pages (Roborazzi covers the
Lists column and channel info with categories off at 1080p), 640 × 360 dp and 720p tvdpi, the parental lock carry-over
(unit-tested), a release build.

Unit / Robolectric (JVM): `CategoryTaxonomyTest` 6 (fold cases taken from merge.py, parser bounds, the shipped asset),
`CuratedCategoriesTest` 6 (built-in vs user list, re-import once on a new version, an install from before curated
categories + parental locks, the asset through the app path, oversized / missing asset), `CategoryListsTest` 4
(display order, fallback rule, Home, guide), `WatchViewModelTest` +4 (no lists while off and display order when on,
turning off falls back once with a message, a category list never used while off, Simple Mode's remembered list),
`ChannelSidebarFocusTest` +4 (Categories entry only when on; Search reports where it was opened; coming back focuses the
bar / the Lists column's entry), `TvNavigatorTest` +1 (`removeWhere`). Roborazzi: 2 new renders
(`sidebar_filters_categories_off`, `channel_info_categories_off`); existing baselines unchanged (they now pass
`showCategories = true`).

### TV review 4 fixes (2026-12-07, Google TV emulator `emulator-5554`, debug build `1.0.181-debug` of `feature/tv-review4-fixes`)
Remote keys via `adb -s emulator-5554 shell input keyevent` (`--longpress` for hold OK), text via `input text`; fresh
install of the debug app (first launch auto-played 1180), real IPTV-org list, logcat for playback. Screenshots in
`docs/screenshots/tv/` (names in TEST_REPORT.md §2).
- **M1:** OK → bar on Pause; Right Right (onto the star, no OK), Back, OK → bar on Pause again. Right, OK on Next (1181),
  Back, OK → bar on Next. Right, OK on the star ("Added to Favorites"), Back, OK → bar on Pause. Simple Mode: OK on Next,
  Back, OK → bar on Pause.
- **M2:** All channels as the list, Options › Program guide opened on Favorites (1180, 1181); OK on 1180 → no message, no
  "Showing" chip, Down → logcat `play: ch 1179` (still All channels). News as the list, guide › Favorites, OK on 1181 →
  "Up/Down now goes through: Favorites" and the chip "Showing: ★ Favorites". Settings › General showed "Up/Down changes
  channels in · Favorites · When TellyBari starts: All channels"; choosing All channels there → the row read "All
  channels".
- **M3:** Settings › Easier to see and use › Text size offers Normal / Large / Extra large; Extra large chosen, then
  Settings (General, Easier, About scrolled to the end), channel list (Down ×5, Up ×6), Options (Down ×5, Up ×3),
  guide (Simple Mode: four rows of All channels), Search (typing, results, Down ×7), number entry ("17"), failed panel with
  countdown — nothing cut or overflowing; in Simple Mode the choice offers only Large / Extra large with "Simple Mode uses
  at least Large". Bengali at Extra large + Simple Mode: channel list, Settings (সহজ ব্যবহার, ভিডিও চালানো), Options.
  Roborazzi covers the banner, dialogs (channel info, exit, PIN), controls, home, start-up and the update popup at Extra
  large.
- **M4:** not visible on a debug build (the update row is hidden when the build cannot update itself); the packaged
  Bengali strings were checked with `aapt2 dump resources` ("নতুন কোনো হালনাগাদ নেই", "হালনাগাদ খোঁজা যায়নি: …").
- **M5 / L11:** list header "TellyBari [◀] Lists and search", "All channels 1179 of 11423" on one line, first row whole
  under the search bar; footer "[OK] Hold to add to Favorites" + "[Back] Search"; Back → search bar with "[Back] Close";
  the same in Bengali ("[ব্যাক] খোঁজ" / "[ব্যাক] বন্ধ").
- **L6:** Program guide activated from Options, later Options → first row. **L7:** Bengali skip-failed row in Simple Mode
  at Extra large shown in full (four lines). **L8:** countdown on a plain panel with an emptying bar (channel 17, HTTP
  404, Simple Mode). **L9:** "One audio track" drawn small and dim between rows. **L10:** "Type a channel name or
  number", typed "news" larger than the rows. **L12:** settings rows spaced in Simple Mode / larger text. **About:** logo
  in the title row while the page scrolls to its last row (debug builds have no "Check for updates" row).
- After switching the app to Bengali from Settings › General the emulator stopped moving focus on D-pad arrows in every
  app (TellyBari and the system "Set up Google TV" screen); Back still worked. `dumpsys input`: dispatch enabled, the
  KeyEvents were delivered to the focused window; `dumpsys input_method`: no keyboard shown (`mInputShown=false`); no
  accessibility service. An Android reboot (`adb reboot`) fixed it (KNOWN_ISSUES).
Not run for these changes: 640 × 360 dp and 720p tvdpi canvases on the emulator (Roborazzi only), real remotes, TalkBack,
the update popup and the "Check for updates" result on a release build.

Unit / Robolectric (JVM): `ControlsStartTest` 7, `QuickActionsStartTest` 4 (rewritten for "always first"),
`TextSizeChoiceTest` 3, `WholeRowsTest` 3 (fails without `WholeRows`), `LineupsTest` +2 (`listAfterPick`,
`startsWithFavorites`), `WatchViewModelTest` +3 (`tuneFromList`). Roborazzi: 18 new `xl_*` renders, 11 baselines
re-recorded on purpose (see TEST_REPORT.md).

### TV review 3 fixes (2026-12-07, Google TV emulator `TellyBari_GoogleTV_1080p`, debug build of `feature/tv-review3-fixes`)
Remote keys via `adb -s emulator-5554 shell input keyevent` (`--longpress` for hold OK); held keys through a virtual
USB keyboard registered with the device's `uinput` tool (real Android auto-repeat; `input keyevent --duration` sends
only one repeat). Real IPTV-org list. Screenshots in `docs/screenshots/tv/` (names in TEST_REPORT.md §2).
- **H1:** Bengali, Simple Mode, channel 17 (HTTP 404) as the only favourite (held OK on its panel, then Simple Mode off
  and on from Options): the panel still shows [▲][▼]; Up → logcat `play: ch 19` and the toast "বদলানোর মতো যথেষ্ট প্রিয়
  চ্যানেল নেই — সব চ্যানেলের মধ্যে বদলানো হচ্ছে"; Up again → 20, no second toast, no "Showing: Favorites" chip; Simple
  Mode off → the channel list is "All channels" again. Not run on the emulator: the "every favourite known not to work"
  variant with two or more favourites (unit-tested).
- **M1 / L2:** Simple Mode guide from Options: one row Earlier / Now / Tomorrow / Later, one summary line, no subtitle,
  four full rows (1178–1181) after choosing All channels, which opened on the playing 1180; Tomorrow → "Tomorrow 6:00 AM –
  6:24 AM" in the summary; the focused cell's ring on the first row and the first row of "Channels in the guide" are
  not clipped. The reviewer's "All channels opened at channel 1" did not reproduce with a playing channel in the list;
  the likely cause (a dead playing channel left out of the list) is handled by `GuideLayout.startRow` (unit-tested).
- **M2:** General scrolled to "Open the home screen", Left, Down → "Easier to see and use" opened at its top, the Simple
  Mode title fully readable and not faded.
- **M3 / L1:** focus moved to Channel info, Back, Right → Options on the first row; Picture size activated, closed,
  reopened → on Picture size; Simple Mode on → first row even though the Simple Mode row was activated. Down from
  Program guide skipped "One audio track" to Subtitles.
- **M4:** Bengali banner "আর 10 মিনিট" next to "9:26 PM – 9:49 PM"; countdown "4 সেকেন্ডে…"; list position "20 / 11423".
- **M5:** banner while "Connecting…" without LIVE; LIVE once playing.
- **M6:** single press 1178 → 1179 and the header "1179 of 11423"; Down held ~3.5 s → 1181 → 1595 (4, then 12, then 30 rows
  per repeat) and the position followed.
- **L3:** not verifiable here: the debug build cannot update itself, so the row is hidden; `UpdateCheckResultTest` covers
  the text choice.
- **L4:** two-by-two hints on the panel (English and Bengali).
- **L5:** Bengali "Removed from Favorites" toast in the list: placed right of the list; rows and footer readable.
- **L6:** Bengali instruction above the field; "news" with the keyboard open → three results above it (ABC News Live 1,
  2, 3 = 64, 65, 66, by number); keyboard Search → title back, first result focused.
- **L8 / Bengali:** "Easier to see and use" / "Accessibility"; Bengali "সহজ ব্যবহার" / "অ্যাক্সেসিবিলিটি", "ভিডিও চালানো",
  "আরও স্পষ্ট রং"; the Simple Mode description fits (four lines in English, also in Simple Mode's larger type).
- During the run the emulator once stopped delivering D-pad arrows to every app (also the system "Set up Google TV"
  screen); a cold boot fixed it (KNOWN_ISSUES).
Not run for these changes: 640 × 360 dp and 720p tvdpi canvases (Roborazzi covers 640 × 360 for the error panel), real
remotes' repeat rates, CH+/CH−, TalkBack.

Unit / Robolectric (JVM): `WatchViewModelTest` +7 (one dead favourite → skip and Up/Down through all channels with one
message; every favourite known dead; two working favourites stay; one failing of two stays; only channel anywhere →
nothing offered; Simple Mode off restores the earlier list, keeps a list chosen meanwhile; at start-up),
`LineupsTest` +1, `LatinDigitsTest` 5, `QuickActionsStartTest` 5, `HeldKeyStepTest` 4, `UpdateCheckResultTest` 3,
`GuideLayoutTest` +1, `SearchTextTest` (ranking) extended, `SearchOrderTest` 2 (Room). 9 TV Roborazzi baselines
re-recorded on purpose (error panel ×5, connecting banner, Options ×3 — see TEST_REPORT.md).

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
