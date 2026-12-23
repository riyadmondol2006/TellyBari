# Known issues

What is not implemented, not reliable, or only partly tested. Controls for anything listed as not implemented are not
shown in the app (AGENTS.md rule 6).

## Not implemented in 1.0 (optional features from the product brief)
- **Background channel validation** (`AppSettings.backgroundValidation`) — hidden on both TV and mobile. Channels
  are only judged by real playback attempts (stream health), never by background probing.
- **Android TV home-screen channel / Watch Next** integration.
- **Recording, timeshift, Chromecast** — not implemented.
- **Other IPTV servers** (Dispatcharr, Jellyfin, local-network servers) — not built in. Many of them can export an M3U
  URL or offer an Xtream login, which work.
- **Deinterlacing control** — left to the device's decoder; TellyBari does not claim or expose deinterlacing.
- **Playback statistics / network diagnostics screens** beyond the per-stream "Playback details" panel.
- **Layout density** setting — hidden on mobile (no compact layout yet).
- **Formats:** HLS, DASH, progressive HTTP and MPEG-TS over HTTP(S) are supported and tested with local fixtures
  (docs/playback.md). RTMP, RTSP, SRT, UDP/multicast are not supported; such playlist entries are skipped.

## In-app updates
- Only builds signed with the release key (CI releases) can update themselves. The earlier local
  `1.0.0-rc.1` test build was debug-signed: uninstall it once before installing a release from GitHub.
- The first in-app update asks Android's "Install unknown apps" permission for TellyBari once. Android cancels the
  pending installation when it asks; TellyBari then waits (up to 5 minutes) until the permission is allowed and the
  user is back in the app, and continues the installation itself with the file it already downloaded and verified.
- On phones with Google Play Protect, the first sideloaded update can show "App scan recommended" (Play Protect has
  not seen the app before). "Scan app" or "More details › Install without scanning" both continue. This dialog belongs
  to Google Play and TellyBari cannot change it. It appeared for both test updates (1.0.105 and 1.0.106), because every
  release is a new file to Play Protect.
- After an in-app update, Android closes TellyBari to replace it. From Android 10 the app cannot reopen itself (Android
  blocks starting an activity from the background — verified on the Android 16 Google TV emulator, log
  "Background activity launch blocked"), so the viewer lands on the home screen; the "Installing…" text says to open
  TellyBari again if it does not come back. On the Pixel 6 (Android 17) it did come back by itself in all three
  tests. On Android 8–9 TellyBari asks Android to reopen it after its own update — not verified (no Android 8–9
  device or emulator here).
- Google's Android developer verification (enforced in some countries since 30 Sep 2026, global rollout planned for
  2027) will block installs and updates of unregistered sideloaded apps on certified devices. The maintainer has to
  register TellyBari once (RELEASE_CHECKLIST.md › Store / distribution).
- When TellyBari was installed by adb or a file manager, Android shows its own confirmation for the first update.
  After that TellyBari is the installer of record and Android 12+ may install later updates without asking.
- Settings › About (TV) and More › About (phone) have "Check for updates" and the automatic-check switch.

## Unverified across the app
- **Long-session memory:** PSS rose from 70 MB to ~100–120 MB during a 25-minute emulator session (120 channel changes +
  10 minutes on one channel). Heap dumps after 0, 60 and 120 channel changes on the 1 GB low-end emulator showed no leak
  (one activity, player, media session and view model; flat listener and coroutine counts); the growth is the playing
  stream's buffer plus bounded caches (logos, Coil's disk-cache index, TLS trust anchors). See docs/performance.md.
  A multi-hour soak has still not been run.
- **Low-end TV performance** was measured only on an emulator (1 GB, 2 cores, software GPU), not on a real TV stick.
  The now-playing bars used to keep the whole UI redrawing (~52 frames/s on that emulator) while the channel list was
  open on the playing channel; on TV they now step ~6 times a second (not re-measured on the emulator yet).
- **Physical Android TV hardware, Android 8–12 and TalkBack** have not been tested at all (TEST_REPORT.md §7).

## Channel categories (D42)
- **Off by default.** Settings › Channels › "Channel categories" turns on the category lists (TV and phone).
- **The curated categories are an informed best effort** made with Claude Haiku agents from each channel's name, country
  and IPTV-org's hint — not data from the broadcasters. Some channels will be in a debatable category (a general
  broadcaster's news-heavy schedule, a "Black Family Sitcoms" FAST channel …). Corrections need a new
  `channel_categories.tsv` (tools/categories/README.md).
- **Channels IPTV-org adds after 2026-12-07** get only the folded IPTV-org categories (most often "General") until the
  file is regenerated.
- **Unknown IPTV-org ids are dropped** by the fold, exactly as in merge.py. `index.m3u` has none today (the import on the
  emulator on 2026-12-08 had 29 ids, all of them among the 16 or in the fold table), so a parental lock on an id outside
  the 16 matches only user-added playlists. A new IPTV-org id would turn into "General" until the fold learns it.
- **Parental controls › Locked categories** lists every category of every list, whether "Channel categories" is on or
  off. A lock on an IPTV-org id that the fold replaces also locks its curated id after the update (e.g. "animation" adds
  "kids"; "public" adds "general", which is a large list) — nothing is ever unlocked by the change.
- **First start after an update with new categories** downloads and imports the built-in list again (~10 s after start,
  in the background; seen on the emulator going from 1.0.181 to this build).
- Search finds channels by their curated category words ("news") whether or not the lists are shown.

## TV interface (`:feature:tv`)

### Not shown on TV
- **Check channels in the background** (`AppSettings.backgroundValidation`): not implemented by the data layer yet,
  so the switch is hidden.
- **Backup / restore on Android 8–9 TVs without a document picker**: Android TV ships a *stub* that claims the
  document-picker intents but only shows "You don't have an app that can do this". TellyBari ignores the stub; on
  Android 10+ it then writes backups to `Download/` through MediaStore (no permission) and restores from the backups
  it saved there. On Android 8–9 without a real picker both rows are hidden.
- **Restore from Downloads only lists backups this installation saved.** Without storage permission Android returns
  only the app's own MediaStore files, so after clearing app data or reinstalling, older backup files in `Download/`
  are not listed (the Restore row is hidden until a new backup exists). A TV with a real document picker can still
  open any file.

### Behaviour worth knowing
- **The Guide key (`KEYCODE_GUIDE`) did not reach the app on the Google TV emulator** (the system handled it). The
  guide is reachable from quick actions, playback controls, Home and any remappable button. Not checked on hardware.
- **Search shows at most 200 results** (`SearchViewModel.MAX_RESULTS`).
- **Changing the app language recreates the activity**, so the stream restarts once.
- **The video keeps playing under Home, Guide, Settings and Search** (they are opaque, so it is not visible); HOME /
  leaving the app stops playback.
- **Sleep-timer "minutes left"** in quick actions is rounded to the nearest minute.
- **Automatic skip of a failed channel** (Simple Mode, or a channel reached by zapping with Settings › Playback › *Skip
  channels that don't work when changing channels* on — the default) starts only for a failure that happens while it
  applies (a channel that had already failed before Simple Mode or the setting was switched on keeps its panel until
  OK / Up / Down). The first press of any button (and Back) only cancels the countdown and does nothing else (D45); the
  channel then counts as chosen, so a viewer who wanted to move on presses Up again. Phones get the same skip but their settings screen does not show the switch yet (owned by the
  phone UI).
- **"Ask before exiting" is on by default on TV.** A TV viewer who had switched it on and back off before this version
  gets the new default once (see DECISIONS D25).
- **Removing a favourite cannot be undone with one key.** The toast says how ("Hold OK again…"; inside Favorites, where
  the row leaves the list: "find it in All channels and hold OK").
- **Long channel names in the channel list** take two lines; that row's "what is on now" line then gives way (it is in
  the banner and the guide). A name too long even for two lines is still shortened.
- **The Simple Mode tip** ("Bigger and simpler: …") shows on the first banner of the first three launches only; after
  "Restore defaults" it can show again.
- **Once on the emulator** (heavily loaded at the time) the channel banner after a cold start appeared ~8 s after launch
  instead of ~2 s; a repeat and the release build showed it at ~2 s. Not reproduced, cause not determined.
- **Home is no longer in Options** (the Options order now follows the review); it stays in Settings › General › "Open
  the home screen", in the start-up setting and in any remappable button.
- **The guide opens on Favorites when there are any** (else Recently watched, else the current list). The list button
  in the guide header switches to the current list or All channels for that visit. Tuning from the guide keeps the
  Up/Down list when it has the channel; otherwise Up/Down follow the guide's list and a message says so once (D39). A
  list chosen in the channel list or the guide is not saved for the next start; Settings › General says which list
  start-up uses. In the channel list, choosing a list in the Lists column only shows it; Up/Down follow it once OK tunes
  one of its channels (D6), so while browsing the list on screen and the Up/Down list can differ.
- **640 × 360 dp canvases (1280 × 720 at 320 dpi):** the guide hides its header clock, shows one summary line and about
  two channel rows; Settings uses a text-only section list. Nothing essential is cut, but the guide is cramped.
- **Emulator only:** after changing the display size at runtime (`adb shell wm size` / `wm density`) the Google TV
  emulator has twice stopped delivering D-pad arrow events to the app (Menu, digits, OK and Back still arrived); a
  cold boot fixed it both times, and arrows kept working through later activity restarts. It happened a third time on
  2026-12-07 (TV review 3 run) with a fixed display size, about ten minutes after a virtual `uinput` keyboard had been
  registered and removed for the held-key test: arrows reached no app, not even the system "Set up Google TV" screen;
  a cold boot fixed it again. Cause not determined. A fourth time on 2026-12-07 (TV review 4 run), right after switching
  the app to Bengali from Settings › General: arrows moved focus in no app (TellyBari, the system "Set up Google TV"
  screen) while Back still worked; `dumpsys input` showed the KeyEvents delivered to the focused window, `dumpsys
  input_method` no keyboard shown (`mInputShown=false`), no accessibility service; `adb reboot` fixed it.
  The lead then tried to reproduce the language-switch case 8 times (2 switches on the 1080p AVD, 6 on the 720p
  low-end AVD; English ↔ Bengali ↔ System, all with the remote): arrows kept moving focus every time, in Settings and
  in the channel list. TellyBari switches language only through Android's per-app `LocaleManager`. Still unexplained;
  **must be checked on a real TV with a real remote** before relying on it. A fifth time on 2026-12-08, at the start of
  the TV review 5 run on the 1080p AVD, before any language change: no key reached TellyBari (not even Back or OK) and
  arrows did not move focus on the system "Set up Google TV" screen; `dumpsys input` showed the KeyEvents delivered to
  TellyBari's focused window, `mInputShown=false`; `adb reboot` fixed it and it did not come back during the run.
- **`:feature:mobile` guide screenshots** (`guide_phone_font13`, `guide_phone_font15`, `guide_phoneLandscape_font20`)
  render the device clock's programme times, so they fail `-Proborazzi.verify=true` at some times of day (seen on
  2026-12-07 ~20:05: only the times differed). `liveTv_simpleMode_phone_font15` is clock-dependent too: on 2026-12-08
  ~03:50 its "Now · 9:30 PM – 10:30 PM · 48 min left" wrapped one word more than the baseline's "5:30 PM – 6:30 PM", and
  nothing else differed. Owned by the phone UI. The `:core:designsystem` baselines pass again. On 2026-12-08 ~04:15 seven
  phone renders failed for the clock only (`guide_phone_font13/15`, `guideAgenda_phone`, `guide_smallPhone_font20`,
  `guide_simpleMode_phone`, `liveTv_simpleMode_smallPhone_font20`, `liveTv_bengali_phone_font15`). CI does not compare
  screenshots, so releases are unaffected; the lasting fix is a fixed clock for the phone screenshot tests (one clock
  through the view models and the guide/player composables).

- **Accepted for 1.0 (low findings from the review 5 re-checks, 2026-12-08):**
  - A toast placed beside the Lists column (e.g. "Removed from Favorites. To add it back…") wraps into a narrow
    column of one or two words per line.
  - The "Up/Down now goes through…" toast can cover the banner's Now/Next lines for a few seconds.
  - Focus rings are cut flat at the top of the list for the first row in Simple Mode (channel list) and on Settings pages
    at Extra large; in Options at Extra large in Simple Mode the focused row's ring touches the right screen edge.
  - The Countries page at Extra large can show an orphan "N channels" line under the title and a sliced row at the
    bottom (the Lists column does not scroll by whole rows).
  - After removing the bottom favourite, the "Search channels" bar was seen ringed for ~0.7 s once in 8 tries before
    focus reached the row (Search never opened).
  - Turning Simple Mode off returns Up/Down from Favorites to All channels without a message.
  - The guide's red "now" line is drawn over cell text.
  - While typing in TV Search, the on-screen keyboard covers part of the results (Back closes it and shows them all).

- **Extra large text (D40):** Channel info is taller than the screen and scrolls (Down from the first buttons reaches
  Hide / Block / Close); the channel list shows three rows in Simple Mode. In Options at Extra large in Simple Mode, with
  the last row (Settings) focused, the first row would stay partly hidden under the title; since TV review 5 such a row is
  not drawn at all (D41), so there is empty space under the title instead. The guide shows three rows at Extra large
  (four at Normal and in Simple Mode, D46). On Home the "Continue watching" card grows with the text and is taller
  than the tiles beside it.
- **Back from Search** opened from the channel list returns to the control that opened it: the search bar, or the Lists
  column's "Search channels" (fixed 2026-12-08, seen on the emulator; before, it returned to a channel row). While the
  keyboard is open, leaving Search takes two Back presses: the first closes the keyboard (Android) and ends typing, the
  second closes Search (TV review 5, L1; it took three). This relies on the keyboard reporting its window insets, as the
  Google TV emulator's keyboard does; a TV keyboard that does not would need one more Back, as before.
- **Up/Down through all channels (D31):** while the Up/Down list cannot be used (fewer than two channels, or none
  known to work) Up/Down and the automatic skip go through all channels and say so once per list. Whether a favourite
  works again is known from the database's "not working right now" mark; the Favorites list re-reads it whenever the
  channel table changes (stream results, refreshes), not on a timer, so the favourites may take over again a little
  later than the mark's expiry.
- **Toasts over the channel banner:** in full screen a toast (for example the D31 message) is bottom-centre and covers
  the lower part of the channel banner for its few seconds. Only the channel list and Options are avoided (D36).
- **"Check for updates" result** is written under the row only while Settings stays open (it is not stored), and only
  for a check started from that row. Not visible in debug builds (they cannot update themselves).
- **Search layout above the keyboard** was arranged for the Google TV emulator's keyboard (a panel in the lower half
  of the screen); a TV whose keyboard covers more of the screen shows fewer results while typing.
- **Held Up/Down acceleration** (D34) was tuned and checked with the emulator's auto-repeat through a virtual
  keyboard; real remotes repeat at different rates (not tested on hardware).
- **Phone (owned by the phone UI), TV review 4:** the shared `text_default` now reads "Normal"; the clearer Bengali
  update wording ("নতুন কোনো হালনাগাদ নেই", "আপনার TellyBari সর্বশেষ সংস্করণ") is shared and shows on phones too. The
  phone's text-size controls are unchanged. (Since 2026-12-08 the phone guide uses `WatchViewModel.tuneFromList`.)
- **Phone (owned by the phone UI):** the shared `settings_simple_mode_summary` ("… and favorites first") no longer
  describes Simple Mode exactly; TV uses the new shared `settings_simple_mode_summary_zapping`, which the phone can
  adopt. The phone's section is still called "Accessibility" (`settings_section_accessibility`); the plain name is the
  new shared `settings_section_easier`. The plainer Bengali words (TV review 3: ভিডিও চালানো, আরও স্পষ্ট রং, নেই, …)
  are shared strings and show on the phone too.

- **A forgotten parental PIN cannot be recovered.** TellyBari has no accounts and no backdoor: the only way to remove a
  forgotten PIN is to clear TellyBari's data in Android settings (Settings › Apps › TellyBari › Storage › Clear data),
  which also removes favourites, history and settings (a backup file made before can be restored afterwards). The PIN
  dialogs say so in one line.
- **Phone (owned by the phone UI), TV review 5:** the shared `WatchViewModel` now puts favourites added later first in
  Simple Mode (D44), on phones too, with the shared message "Changing channels now goes through your favorites". The new
  `channelsIn` / `tuneFromChosenList` (D6) are additive; the phone's channel list still makes a chosen list the
  Up/Down list at once until the phone UI adopts them.
- **Guide summary** keeps one description line; the full text is in the details dialog of a programme that is not on
  now. For a programme on now OK tunes, so a long description cannot be read in full in the guide (D46).

### Not tested (see docs/tv-ui.md › Testing)
- The TV review 5 changes with TalkBack (only `uiautomator dump` text was read), in Bengali, at 640 × 360 dp and on a
  release build; the held-key row position (N) on the emulator (Robolectric only); the facet counts (L6) on the
  emulator (`ChannelRepositoryTest` only).
- Real Android TV / Google TV hardware and physical remotes (true auto-repeat timing, CH+/CH−, Guide, Last-channel and
  media keys from a real remote), 4K output, Android 8–12 TVs.
- TalkBack on TV.
- The notification-permission dialog for reminders (the permission was already granted on the emulator image).
- A real document picker; favourite-group create/rename/delete/reorder; custom channel numbers; adding guide sources by
  URL (adding / deleting channel lists by URL was tested on 2026-12-07); the sleep timer running out (goodnight
  screen); the playback-details overlay.
- The TV review 3 and TV review 4 changes at 640 × 360 dp and 720p tvdpi on the emulator (only 1080p was run; Roborazzi
  covers 640 × 360 dp for the error panel and the controls); the TV review 4 update-popup wording and "Check for updates"
  result on a release build (debug builds cannot update themselves; the strings were checked in the APK); the "every favourite
  known not to work" fallback with two or more favourites on the emulator (unit-tested only).
- 720p at tvdpi (1280 × 720 at 213 dpi) on the emulator for the 2026-12-07 changes (only the 320 dpi variant and the
  960 × 540 dp Roborazzi renders were checked); Bengali at 640 × 360 dp.

## Provider accounts: Xtream and Stalker (D50)
- **Never tested with a real provider.** No real account was available: sign-in, channels, guide, links and errors were
  tested against local imitation servers only (unit tests, and on the Google TV emulator with the remote; see
  TEST_REPORT.md). Panels and portals differ, so some may not work yet; please report the kind
  of server and what the app said, **never your login**.
- **Live channels only**: no films, series, catch-up or recordings.
- An address typed into one form is not carried over when you go back and choose another kind of source.
- **A login cannot be edited.** If it changes, delete the account and add it again (favorites come back with the channels).
- **Stalker portals have no program guide yet**: they send it in a format of their own, not XMLTV. A guide address that
  has the same channel ids can be added separately. Xtream accounts load their guide.
- Portals that insist on a serial number, device id or signature refuse the login: TellyBari does not make these up.
- Adult channels that a portal leaves out of its full list are missing; those it marks as censored are in the "Adult"
  category, so the parental lock can cover them.
- Kodi's client sends a portal regular "still here" requests while a channel plays; TellyBari does not. If a portal stops
  streams because of that, the player reconnects with a new link.
- A channel does not play when the server of an account typed with `https://` leads to an `http://` address that has the
  user name, password or MAC address in it: TellyBari does not send a login unencrypted that was typed for an encrypted address. If the provider
  allows it, add the account with `http://` instead.
- Some servers may only accept certain apps by their name (User-Agent); there is no setting for that.
- Guides over 60 MB (400 MB unpacked) are not loaded; the channels still work.
- A channel that is playing goes on when its account is switched off, until the channel is changed or the stream breaks.
- One-time links: only the start of a plain stream is protected from being opened twice. A portal that hands out one-time
  *playlists* (.m3u8), or answers "try again at once", is not catered for; none is known.
- A list added with version 1.0.232 or older that consists of nothing but video-site pages keeps showing them (an import without a single
  channel never replaces the old one). Delete the list.
- A guide that is switched on while the guides are being refreshed is loaded with the next refresh; "Refresh now" loads it at
  once.
- Accounts limited to one connection may refuse the next channel for a moment after a quick change; the retry covers it.

## Phone / tablet interface (`:feature:mobile`)

### Not shown on mobile
- **Remote control** settings section: TV only (D-pad / number keys).
- **Layout density** (`AppSettings.density`): the phone lists have no compact variant yet, so the setting is hidden.
- **Check channels in the background** (`AppSettings.backgroundValidation`): not implemented by the data layer yet,
  so the switch is hidden.
- **Number entry**: no on-screen number pad on phones (channel numbers can still be searched in Channels).

### Behaviour worth knowing
- **Channel logos from `i.imgur.com` were slow on the test phone's network** (cause not determined; the same URLs
  loaded in under 1 s from a computer on the same LAN). Mitigated: logos use a separate client with short timeouts
  (6 s connect / 10 s read / 15 s total) and the channel monogram appears after 1.2 s while a logo is still loading.
- **Search shows at most 200 results** (`SearchViewModel.MAX_RESULTS`); the count line then reads "200 channels".
- **Snackbars cover the bottom rows of a list for ~4 s** (Material behaviour); a tap there hits the snackbar.
- **Changing the app language recreates the activity** (per-app locale, MainActivity), so the stream restarts once.
- **After leaving fullscreen while the phone is sideways the screen stays portrait** until the phone is held upright
  or the user leaves Live TV (deliberate, so it does not jump straight back into fullscreen).
- **Phone held sideways on Channels / Guide / Favorites**: rail + mini player leave about 2–3 rows of content.
- **Reminder set / cancelled** is confirmed inside the program sheet; the guide's snackbar for these two messages is
  suppressed on phones (the sheet is the only place reminders are set on mobile).
- **Previous / Next in the Live TV card never move up between channels** (the card keeps the room of a program block
  even without guide data and never gets shorter while shown), but a channel with a longer name or a note can move them
  down a little; the space kept for missing guide data shows as a gap under "Program information unavailable".
- **Very large text on Live TV**: the card takes at most 55 % of the space under the video and its information scrolls
  inside it (the buttons stay visible); at font scale 2.0 about one lineup row is visible below the quick actions.
- **Navigation labels** follow the system font size only up to 1.5× (and shrink up to 30 % to fit); larger system
  font sizes do not make them bigger.
- **The Simple Mode tile** is the last quick action on Live TV (the row scrolls sideways); the switch at the top of More
  is the easy place to find it.
- **Guide layout choice (Grid / Agenda) lasts for the session only** — it is not a saved setting (that would need a
  new `AppSettings` field). In the grid, the text-scaled 30-minute width means about 30–45 minutes per screen at very
  large text; the Agenda is the default there.
- **Phone held sideways with very large text, Guide**: the day chip, filter chips, time buttons and the Grid/Agenda
  chips share one row; the filter chips scroll underneath the layout chips.
- **Automatic skip in Simple Mode** is cancelled by any touch anywhere in the app (by design), including scrolling the
  lineup.
- **Guide clock labels**: the guide uses the device clock; screenshot tests therefore compare with a 2 % tolerance.

### Not tested on a real device (see docs/mobile-ui.md › Testing)
- Large system font sizes (1.3 / 1.5 / 2.0): Robolectric screenshots only (1.3 and 2.0 for the main screens, 1.5 for
  Live TV, Channels and Guide); the phone's font size was not changed. The app's own Extra large text size was not
  rendered separately (it scales the same type tokens; Simple Mode at 2.0 was).
- The built-in channel list turn-off confirmation, the delete-source confirmation, adding a channel list typed without
  https:// (the address rule is unit-tested) and the Agenda channel picker: not exercised on a device or in screenshots.
- TalkBack (labels/semantics were checked with `uiautomator dump` only).
- The volume edge gesture (brightness was tested).
- The left/right swipe and "Channel list and guide" (D49): unit and Robolectric tests only. Their interplay with
  Android's own Back gesture, picture-in-picture and TalkBack was not tried on a device.
- Writing and restoring an actual backup file (both file pickers were opened and cancelled).
- Tablets and foldables (Robolectric screenshots only), multi-window, Android 8–11 (the `onUserLeaveHint`
  picture-in-picture path), hardware keyboard / D-pad on phones.
