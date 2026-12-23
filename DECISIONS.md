# Architecture & product decisions

Each entry: decision, why, trade-off. Newest last.

### D1 — Native Kotlin + Jetpack Compose, one APK for phone and TV
One `MainActivity` chooses the TV or mobile UI at runtime (`UiModeManager` television mode or the
`android.software.leanback` feature). Both share data, playback, settings and ViewModels.
*Trade-off:* one APK carries both UIs (larger than a split build), but users install one thing and
F-Droid/GitHub distribution stays simple.

### D2 — Manual dependency injection instead of Hilt
`AppGraph` (interface in `:core:ui`) is implemented by `AppContainer` in `:app`. About ten singletons;
explicit construction is easy to read and keeps build time, method count and AGP-9 compatibility risk low.
*Trade-off:* no compile-time graph validation; mitigated by the graph being small.

### D3 — Modules
`:core:model` (pure contracts), `:core:parsing` (pure JVM logic, fast tests), `:core:data`, `:core:playback`,
`:core:designsystem`, `:core:ui` (shared ViewModels + strings), `:feature:tv`, `:feature:mobile`, `:app`.
Split where it buys testability or parallel development; no deeper layering.

### D4 — Toolchain
AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Gradle 9.9.3, compileSdk 37.2 / targetSdk 37 / minSdk 26.
Kotlin 2.5.0 was available but brand new; 2.4.21 + KSP 2.3.x is a combination already proven on this machine.
compileSdk minor 2 is required by Compose 1.13 (BOM 2026.12.00).

### D5 — Settings as one JSON document in DataStore
`AppSettings` is a `@Serializable` data class with defaults for every field. Unknown keys are ignored, so
backups from other versions and app upgrades deserialize safely; backups reuse the same serializer.

### D6 — The zapping lineup lives in the shared WatchViewModel
The channel list filter (All / Favorites / Category / Country / Language / Recent) *is* the Up/Down lineup, so
"what the list shows" and "where Up/Down goes" can never disagree. Picking a channel from a filtered list
switches the lineup to that filter; a channel tuned from search/number zaps to the nearest number in the lineup.
*Since 2026-12-08 (TV review 5, E):* **looking at a list never changes Up/Down.** The TV channel list opens on the
Up/Down list; another list chosen in its Lists column is only shown (`WatchViewModel.channelsIn`, additive), and Up/Down
follow it when OK tunes one of its channels (`WatchViewModel.tuneFromChosenList`, additive; also on Browse screens), with
"Up/Down now goes through: News" once. A viewer who only looked at News and closed the list still zaps through the list
they had. The "Showing: …" chip and Settings › General › "Up/Down changes channels in" read the Up/Down list, so they
always say what Up/Down really do. *Trade-off:* while browsing, the list on screen and the Up/Down list can differ (the
list's header names the list on screen). The phone still makes its chosen list the Up/Down list at once
(`setLineupFilter`; owned by the phone UI, which can adopt the two additive functions).

### D7 — Rapid zapping: instant feedback, delayed start
The banner/state change instantly on every press. A single press starts the stream immediately; presses within
450 ms of the previous one stop the old stream at once and start the newest channel after a 300 ms settle,
so holding Up does not open dozens of network connections. The playback engine is additionally
latest-request-wins.

### D8 — First launch picks from a ranked, verified candidate list
`firstLaunchCandidates()` ranks a short curated list of widely available channels plus device-country channels,
and the ViewModel tries at most 6 (each bounded by the connect timeout), then shows a clear
"no channel is responding" state with Retry / Browse. Never an infinite loading screen.

### D9 — History is recorded after 4 s of real playback
Zapping through channels does not pollute "Recently watched", and resume-on-launch only returns to channels
that actually played.

### D10 — Brand name stays in Latin script in every language
"TellyBari" is not transliterated in Bengali strings, keeping one consistent identity.

### D11 — Cleartext HTTP allowed for streams; TLS never weakened
~20% of IPTV-org streams are plain HTTP. `network_security_config.xml` permits cleartext but trusts only
system CAs. Playlist/EPG metadata downloads refuse HTTPS→HTTP redirects. See SECURITY.md.

### D12 — No Android auto-backup
`allowBackup=false`; favorites/settings move between devices via the explicit, local backup file only.
Nothing is sent to Google Drive.

### D13 — Naming check (2026-12-07)
Web search found no existing product named "TellyBari". Adjacent names exist: *Telebari* (Italian broadcaster
in Bari with an iOS app), *Telly* (US free smart-TV company; Czech IPTV service Telly s.r.o.). "Telly" is a
common English word for television. Not judged a blocking conflict; a formal trademark search is on the
release checklist before any public release.

### D14 — In-app updates from GitHub Releases
Sideloaded users (TV boxes especially) would otherwise never update. TellyBari checks the project's GitHub Releases
once a day (setting, on by default), shows a two-button popup, downloads the APK, verifies SHA-256 + package + version
+ signing certificate and installs through `PackageInstaller` (one system confirmation; later updates can be silent on
Android 12+ once TellyBari is the installer of record).
*Trade-off:* `REQUEST_INSTALL_PACKAGES` is not allowed for this purpose on Google Play; a Play/F-Droid build would need
a flavor without the updater.

### D15 — Versioning and releases
`versionName = <major>.<minor>.<build>`, `versionCode = <build>` = commit count on `main` (monotonic as long as `main` is
never rewritten). Every push to `main` is tested, signed with the release key from GitHub secrets and published as a
release `v<versionName>`. One universal APK (no ABI or density splits) serves phones, tablets and TVs.

### D16 — A failed channel keeps the fullscreen remote (2026-12-07)
The "channel not working" panel has no buttons. Up/Down change channel, Left/Right/Menu do what they do in
fullscreen, OK means Try again, digits type a number, Back leaves a small status strip. The panel shows the keys
as large chips instead. Reason: elderly-viewer reviews found focusable Try again / Next channel buttons created a
second remote model (Left/Right moved between buttons instead of opening the list/options). The "nothing playing"
panel keeps its two buttons (it has no channel to retry).

### D17 — Simple Mode zaps once per physical press (2026-12-07)
In Simple Mode every channel key (D-pad Up/Down, CH+/CH−, Page Up/Down) acts on the first KEY_DOWN only; auto-repeat
is ignored so a key held by a trembling hand changes one channel. Normal mode keeps auto-repeat zapping (D7).

### D18 — The guide starts on the viewer's own channels (2026-12-07)
The guide opens on Favorites when there are any, else Recently watched, else the current Up/Down list, and offers a
list button to switch. `GuideUiState.channelsFilter` (additive) says which list the loaded rows belong to so the
guide can position itself on the right rows.

### D19 — Baseline Profile generated on a low-end TV emulator and committed by hand
`:baselineprofile` (androidx.baselineprofile / Macrobenchmark 1.5.0, works with AGP 9.5.3) records rules from
remote-control journeys: cold start to live video, channel list, zapping, quick actions, guide, Home. They are generated
with `adb -s <device> shell am instrument …` and merged into `app/src/release/generated/baselineProfiles/baseline-prof.txt`
by hand (docs/performance.md), not with the Gradle task, because that task installs on every connected device.
R8 dex layout from a separate start-up profile was measured and not adopted: no clear gain over the profile alone, and
+0.18 MB APK (two dex files). *Trade-off:* the profile must be regenerated after large UI or library changes.

### D20 — Low-RAM devices get smaller buffers and image caches, nothing else changes
`DeviceMemory.isLowRam`: Android's low-RAM flag, a per-app heap ≤ 128 MB, or < 1.5 GiB RAM. Such devices cap buffered
media at 12/16/24 MiB (instead of 24/40/64 MiB) per buffer profile, keep 6 % of the heap for decoded logos (instead of
12 %), decode JPEG logos as RGB_565 and use ordinary (not hardware) bitmaps for logos. Buffer durations, features and
visuals are unchanged. *Trade-off:* at high bitrates (> ~8 Mbit/s) a low-RAM device holds fewer seconds of video.

### D21 — The lineup is re-evaluated when an unavailability expires, not on a timer
Temporary unavailability is the only time-dependent part of a lineup. Instead of re-querying all channels every five
minutes (also in the background), the repository waits for the next stored `unavailable_until` (re-checked at least
every 30 minutes while one is pending). *Trade-off:* a wall-clock change is noticed within 30 minutes, not 5.

### D22 — Parsing runs at background thread priority
Playlist and guide parsing and the guide's bulk insert run at `THREAD_PRIORITY_BACKGROUND` (restored afterwards), so on
2-core boxes the UI thread and the player win the CPU. Refresh work keeps its WorkManager constraints (network
connected; no idle/charging constraint, which on TV boxes either always holds or would postpone updates indefinitely).

### D23 — No tunneled playback; video size follows the display
Tunneling is not enabled: support is device-specific and often broken on cheap boxes (black video, A/V sync, HLS
discontinuities), first-frame and dropped-frame reporting differ, and it cannot be verified without hardware. Adaptive
video selection is already limited to the display size by Media3's default
(`isViewportSizeLimitedByPhysicalDisplaySize = true`), verified on the 720p emulator (a 240p–1080p HLS channel decoded at
432p/720p only); a hard `maxVideoSize` is not set, so single-rendition 1080p channels still play.

### D24 — A dead channel reached by zapping is skipped, also outside Simple Mode (2026-12-07, TV review 2)
Outside Simple Mode, a channel that fails after the viewer changed channels (D-pad Up/Down, CH+/CH−, Page Up/Down, media
next/previous, the controls' Previous/Next, a phone swipe) moves on after the same visible 6-second countdown as Simple
Mode, in the zap direction, at most 5 times in a row. A channel chosen directly (number, channel list, guide, favourites,
search, resume, Last channel) keeps the "not working" panel: the viewer asked for that one. A key pressed during the
countdown makes the channel a choice (a failed retry then shows the panel, not a new countdown). Simple Mode keeps
skipping every failed channel. Settings › Playback › *Skip channels that don't work when changing channels*
(`AppSettings.skipFailedWhenZapping`, default on) turns it off; in Simple Mode the row reads "On · Included in Simple
Mode". The logic is in the shared `WatchViewModel`, so phones get it too (their settings screen does not show the switch
yet). *Trade-off:* a viewer zapping slowly past several dead channels sees countdowns instead of the panel.

### D25 — TVs ask before exiting by default (2026-12-07, TV review 2)
On TV, Back on the live picture opens "Exit TellyBari?" (focus on *Keep watching*, Back = stay) unless the viewer turned
*Ask before exiting* off; phones keep their default (off). Additive contract change: `AppSettings.confirmExitChosen`
(default false) plus `asksBeforeExit(isTv)` / `withConfirmExit(on)`. A TV toggle sets both fields, so the viewer's choice
is kept from then on. *Trade-off:* settings are stored with every default written out, so a TV viewer who had turned the
option on and back off before this version cannot be told apart from one who never touched it and gets the new default
(one switch away).

### D26 — Remote hints are keycaps plus plain text, never pills (2026-12-07, TV review 2)
Key hints ("[OK] Try again", "[▲][▼] Change channel", "[◀] Lists") draw each key as a small raised keycap followed by
plain text, so they no longer look like the focusable pill buttons. Hint texts live in `:feature:tv` (the keys are TV
keys); the old combined `key_hint_*` strings left `:core:ui`. The controls' legend now describes the bar's own keys
([◀][▶] Choose a button, [OK] Select, [Back] Close) instead of the fullscreen keys, which do something else while the bar
is open. Numbers in the TV UI use Latin digits in every language (`ProvideLatinDigits` adds `-u-nu-latn` to the
resources' locales), matching the remote and the keypad.

### D27 — Controls stay 10 s (15 s in Simple Mode), then arrows rest for 1 s (2026-12-07, TV review 2)
`TellyTimeouts` (design tokens that never collapse under reduced motion): controls hide after 10 s without a key (15 s in
Simple Mode); for 1 s after they hid by themselves the D-pad arrows are ignored on the live picture, so a slow press meant
for the bar neither zaps nor opens a panel. OK, digits, CH+/CH− and Menu still act at once.

### D28 — A few-times pointer to Simple Mode, kept in AppSettings (2026-12-07, TV review 2)
The first channel banner of the first three launches (Simple Mode off, some key mapped to Options) adds one line:
"Bigger and simpler: [▶] Options › Simple Mode", written for the viewer's own mapping. Never a dialog (zero
configuration). The count is `AppSettings.simpleModeTipShown` (additive): AppSettings is the only persisted store in the
contract; it travels with backups and resets with "Restore defaults", where showing the tip again is harmless.

### D29 — Update notes for viewers come from commit trailers (2026-12-07)
The update popup is read by elderly viewers, often in Bengali, so it must not show commit subjects. CI builds the
popup's notes only from `Release-note:` and `Release-note-bn:` commit trailers (plain sentences, see CONTRIBUTING.md);
the app shows the Bengali notes when it runs in Bengali and hides "What's new" when a release has none. The GitHub
release page keeps the full commit list for everyone else.

### D30 — A search bar in the TV channel list; Back reaches it first (2026-12-07, owner request)
The owner found no search in the TV channel list: it was the last entry of the Lists column. The list now shows a
"Search channels" bar above the rows, Search is the first entry of the Lists column, and the cue reads "Lists and
search". Back on a channel moves focus to the search bar and Back there closes the list (the owner's choice), so search
is one key away from anywhere in an 11k-row list. *Trade-off:* closing the list from a channel takes two Back presses
instead of one; the footer shows "[Back] Close" on the search bar so the second press is expected.
*Since 2026-12-08:* Back from Search opened in the channel list returns to the control that opened it — the search bar
(Down then goes to the channel focused before) or the Lists column's "Search channels" — not to a channel row
(`SidebarSearchOrigin`, reported by the TV review 4 pass).


### D31 — Up/Down never do nothing: a list they cannot use falls back to all channels (2026-12-07, TV review 3)
With one favourite that did not work, Simple Mode made Favorites the Up/Down list and the viewer sat on "temporarily
unavailable" with "▲▼ Change channel" shown while Up, Down and the automatic skip did nothing. Now, when the Up/Down list
has fewer than two channels, or every channel in it is known not to work (marked unavailable, or the one failing right
now), Up/Down and the automatic skip go through all channels, and one plain message per list says so. The chosen list
is kept: as soon as two favourites work again, Up/Down use them again. Turning Simple Mode off returns to the list used
before Simple Mode put favourites first (unless the viewer chose another list meanwhile). The rule is
`Lineups.needsAllChannels` in the shared `WatchViewModel`, so phones get it too. Additive contract change:
`WatchUiState.zapsThroughAllChannels` and `WatchUiState.canChangeChannel` (UIs hide the "Showing: …" chip and never
offer Up/Down, Previous or Next when there is no other channel). All channels are loaded only while the fallback is
needed. *Trade-off:* in that state Up/Down can leave the viewer's favourites for channels they never chose; the message
says so.

### D32 — Numbers are formatted through Latin-digit helpers (2026-12-07, TV review 3)
`%d` formatted in Bengali gives Bengali digits ("আর ৩৬ মিনিট") next to Latin times and remote keys. Every resource string
or plural that takes a number now goes through `LatinDigits` (`:core:ui` `text/LatinDigits.kt`):
`latinStringResource` / `latinPluralResource` in Compose, `Resources.latinString` / `latinQuantityString` elsewhere.
They format with the language's locale plus `-u-nu-latn` (falling back to `Locale.ROOT`), so text, plural forms and
separators stay Bengali and only the digits are Latin. TV's `ProvideLatinDigits` stays as a second line of defence.
The phone UI adopts the helpers for its own call sites.

### D33 — Options always opens on its first row (2026-12-07, TV review 3; changed in TV reviews 4 and 5)
Remembering the last *focused* row made Options reopen scrolled to the bottom after the viewer merely passed over
"Channel info" (review 3). Review 3 then opened on the row last activated with OK; review 4 (L6) found that still
surprising, so Options now always opens on its first row, in every mode (`QuickActionsStart`). Returning from Settings
or the Guide opened from Options still lands on the row that opened them. *Since TV review 5 (F):* that first row is
**Program guide**, which changes nothing when OK is pressed on it by accident, instead of Add/Remove Favorites, which a
stray OK toggled (and in Simple Mode with it what Up/Down go through). Simple Mode stays second, so the Simple Mode tip
("[▶] Options › Simple Mode") still matches; the favourite row follows Last channel (normal: Program guide, Simple Mode,
Settings, Last channel, favourite, …; Simple Mode: Program guide, Simple Mode, Last channel, favourite, Sleep timer,
Settings). Status lines with nothing to choose ("One
audio track", "No subtitles") are shown but not focusable, so OK never does nothing; since review 4 (L9) they are drawn
as information (smaller, dimmer text and icon, no row height or container), not as rows.

### D34 — A held Up/Down speeds up in long lists (2026-12-07, TV review 3)
11,423 channels at five rows a screen and no CH+/CH− on many remotes. A press still moves exactly one row; a held key
moves 4, then 12, then 30 rows per repeat after 0.7, 2 and 4 s (`HeldKeyStep`), and stops on release. The list header
shows the focused row's position in lists of 20+ rows ("1182 of 11423"). No extra footer text about jumping: the search
bar is always visible above the list and the footer already explains holding OK. *Trade-off:* the step sizes were
tuned on the emulator's auto-repeat; real remotes repeat at different rates.
*Since 2026-12-08 (TV review 5, N):* "17 of 11421" in the header read like a channel number. The header now gives the
list's size ("11423 channels") and shows the row only while a held key scrolls fast and 2 s after, worded as a row with
thousands separators ("Row 1,182 of 11,423"), and never in Simple Mode.

### D35 — A word at the start of any word of a name is a name match (2026-12-07, TV review 3)
"news" listed News 12+ (1193) before lower-numbered "ABC News …" because a name prefix ranked above a word inside the
name. Both are now the same rank (`MatchRank.NAME_PREFIX`, the same rule in `SearchQuery.rank` and the SQL), so name
matches are listed by channel number, ahead of channels matching only by category, country or tvg-id.

### D36 — Edge fades only when something is hidden; toasts avoid side panels; Simple Mode guide (2026-12-07, TV review 3)
`rowEdgeFade` (design system) fades a list edge only while a row or part of one is hidden beyond it — never over a fully
visible row with only padding left (it looked disabled). Settings and Options use it; each Settings page has its own
list state and opens at its top. Toasts are centred beside an open channel list or Options (`TvToastState.reservedStart
/ reservedEnd`). In Simple Mode the guide drops the two weekday buttons and its subtitle and keeps the summary to one
line (naming the day when it is not today), so four rows fit at 1080p; the weekdays stay reachable with Later.

### D37 — English is the only required language (2026-12-07, owner decision)
Every user-visible string must exist in English. Bengali (and any other language) translations are welcome but
optional: Android falls back to English for a missing string, lint reports `MissingTranslation` only as information,
and update notes fall back to the English `Release-note:` lines. The existing Bengali translation stays.

<!-- D37 is the owner's decision "English is the only required language", added on develop in parallel. -->

### D38 — The controls open on Play/Pause in Simple Mode, else on the last button used (2026-12-07, TV review 4)
The controls remembered the last *focused* button: after merely moving onto the star, a later OK opened the bar on "Add
to Favorites", so a double OK silently changed favourites (and, in Simple Mode, what Up/Down go through). Now
(`ControlsStart`): in Simple Mode the bar always opens on Play/Pause (Try again while the channel does not play);
otherwise on the button last activated with OK this session — never on one merely moved over, and never on Favorite:
it toggles, so opening on it would let the next double OK undo the viewer's own change (a refinement of the review's
decision, called out to the lead). A dialog or the Guide opened from the bar still returns to its button.

### D39 — Tuning from the guide keeps the Up/Down list when it has the channel (2026-12-07, TV review 4)
The guide opens on Favorites (D18), and OK there made Favorites the Up/Down list: a viewer zapping through All channels
was left with two channels. `WatchViewModel.tuneFromList` (additive; the TV guide uses it, phones can adopt it) keeps
the Up/Down list when it is All channels, goes through all channels anyway (D31) or contains the picked channel;
otherwise Up/Down follow the guide's list and the TV says so once: "Up/Down now goes through: Favorites"
(`Lineups.listAfterPick`). Settings › General › "Up/Down changes channels in" now shows the list Up/Down use right now
(as the banner's "Showing: …"), with "When TellyBari starts: …" under it (`Lineups.startsWithFavorites`, the rule
start-up uses) and, while a list cannot be used, why all channels are used. Choosing All channels or Favorites only there
applies now as well as at start. *Trade-off:* a list chosen in the channel list or the guide is still not saved for the
next start; the row says which list start-up uses.
*Since 2026-12-08* phones use the same rule: the phone guide made the list it shows (Favorites first) the list that
swipes and Previous / Next go through; it now tunes with `tuneFromList` (`MobileNav.watchFromGuide`) and says "Changing
channels now goes through: …" when the list changes.

### D40 — TV text size: Normal / Large / Extra large; layouts adapt at Extra large (2026-12-07, TV review 4)
TV offered only a Large text switch (1.15×) in "Easier to see and use", although `TextSize.EXTRA_LARGE` (1.3×) existed.
Both "Easier to see and use" and Appearance now offer Text size: Normal / Large / Extra large. Simple Mode uses at least
Large and Extra large applies when chosen — the larger wins, they never multiply (`AppSettings.effectiveTextSize()`,
additive in `:core:model`; the theme exposes `Telly.textScale`). In Simple Mode the choice offers only Large and Extra
large (Normal would change nothing) and says "Simple Mode uses at least Large". The shared `text_default` reads
"Normal" (also on phones). At Extra large: the channel list and Options take 45 % of the width; the channel count sits
on the list-name line when it fits; the guide uses Simple Mode's compact header (four rows fit); the error panel leaves
out its icon and explanation line (the key hints say the same); dialogs scroll when taller than the screen and keep the
focused button clear of the fading edge; dialog buttons wrap instead of being cut; the PIN / number keypad sits beside
the digits (it no longer fits under them, not even at Normal with an error line); settings summaries get one more
line. Roborazzi renders at Extra large (`xl_*`, also Bengali and Simple Mode) cover the main surfaces.
*Trade-off:* at Extra large in Simple Mode, Channel info scrolls (Down reaches Hide / Block) and the channel list shows
three rows.

### D41 — Lists scroll by whole rows; the list's cue and keys have their own place (2026-12-07, TV review 4)
Android TV's default keeps the focused row near the middle while scrolling, which leaves a half row under the channel
list's search bar (and under Options' and Settings' titles). `WholeRows` (`:feature:tv` components) brings a focused row
into view by the least distance that keeps it whole and clear of the bottom fade, then far enough that the top row is
whole (or, at the end of a list, shows the top row in full when the focused row still ends above the safe area). The
channel list, Options, Settings pages and Search results use it; their top edge fades only while a row is really cut
(`rowEdgeFade(onlyCutRows)`). The channel list's "[◀] Lists and search" cue moved beside the logo (it read as one
phrase with the list's name), and while a channel row is focused the footer also says "[Back] Search" next to the OK
hint (D30 is kept: Back on a channel focuses the search bar, Back there closes the list; the bar says "[Back] Close").
Settings › About shows its logo in the fixed title row (as a list row it was sliced under the title when the page
scrolled). *Trade-off:* the footer takes two lines in the default list width, one channel row fewer.
*Since 2026-12-08 (TV review 5, L3):* Settings' section list scrolls by whole rows too, and a row still cut by the top
edge (possible only at the very end of a list, where it cannot scroll further) is not drawn at all instead of fading
(`rowEdgeFade(hideCutTopRow)`), so no sliced row ever sits under a title; the space stays empty.

### D42 — Curated channel categories, off by default (2026-12-08, owner request)
The owner asked to organise and categorise all channels properly, with the categories option off by default and turned
on in Settings. IPTV-org's own categories are uneven (in December 2026, 2,729 of its 11,423 channels were only "General"
and 1,534 had none; 29 overlapping ids such as comedy / family / culture). TellyBari now has 16 plain categories
(`CategoryTaxonomy` in `:core:parsing`, ids in `KnownCategories.displayOrder`), shown in this order: News, Sports, Movies,
Series, Entertainment, Kids, Music, Documentary, Lifestyle, Education, Religious, Business, Shopping, Parliament &
government, Weather, General last. The curated file `core/data/src/main/assets/channel_categories.tsv` (1,470 rows) was
made by Claude Haiku agents judging each channel's name, country and playlist hint (tools/categories/README.md): an
informed best effort, **not data from the broadcasters**.
- **Import rule:** for the built-in IPTV-org list only, a channel's categories are its curated row (by channel key), else
  `CategoryTaxonomy.fold(playlist categories)` — the same rule as `tools/categories/merge.py`: IPTV-org ids mapped into
  the 16 (animation → kids, comedy / family / culture / interactive → entertainment, cooking / travel / outdoor / auto /
  relax → lifestyle, science → documentary, classic → movies, public → general), unknown ids dropped, "general" only when
  nothing specific remains, at most two. User-added playlists keep their own group titles.
- **Existing installs:** the file is read once per process off the main thread (at most 256 KB, invalid rows skipped);
  its version (fold-rule version + content hash) is stored with the import (`meta` `categories.version`). A different
  version makes the built-in list stale, so the next start downloads and merges it in full even when IPTV-org's file did
  not change (no ETag, no same-hash shortcut) — on the emulator ~10 s after the first start of the new version.
- **Parental locks** match category ids. A lock on an id the fold replaces (e.g. "animation") also locks its curated id
  ("kids") when the list is imported with new categories; nothing is unlocked, so no lock silently stops applying.
- **Setting:** `AppSettings.showCategories` (additive, default false), Settings › Channels › "Channel categories — Show
  lists such as News, Sports and Movies" on TV and phones. While off there is no category entry point: TV Lists column
  "Categories ▸", Home's "Browse by category" (TV and phone), the phone's Categories chip and picker, and the categories
  line of channel info. The guide's list choices follow the Up/Down list. A category list in use when the switch is
  turned off — Up/Down, the guide, a category screen on the TV stack (also one restored after a re-creation), Simple
  Mode's remembered list — becomes All channels, and a short message says so once: "Channel categories are off — showing
  all channels" (like D31's). Search still matches the curated ids, and Parental controls › Locked categories lists every
  category whether the switch is on or off.
*Trade-off:* some channels will sit in a debatable category, and channels IPTV-org adds later get only the folded
playlist categories until the file is regenerated; since the switch is off by default nobody sees the lists unless they
ask for them. The first start of a version with new categories costs one extra full download (~2.7 MB) and import.

### D43 — Back in the guide's grid goes to its day and list buttons (2026-12-08, TV review 5)
On a long list (opened on channel 1180) the only way from the grid back to the day and list buttons was Up from the
first row. Now, with the same model as the channel list's search bar (D30): **Back in the grid moves focus to "Now"**
and keeps the grid's position; **Back there closes the guide**; **Down** from any day button or the list button
returns to the same programme. The corner above the channel column says what Back does: "[Back] Days and lists" while
the grid has focus, "[Back] Close" on the buttons. The grid's accessibility node gets a click action named for what OK
does ("Watch" on a programme on now or an empty row, "Program details" otherwise) and a description that names
unavailable states ("Program information unavailable", "Loading…", "Not working right now"). *Trade-off:* closing the
guide from the grid takes two Back presses instead of one; the corner hint makes the second press expected.

### D44 — Simple Mode puts favourites added later first, once two of them work (2026-12-08, TV review 5)
Simple Mode made Favorites the Up/Down list only when it was switched on (or at start-up). A viewer who switched it on
first and then added three favourites kept zapping through all channels while Settings said "When TellyBari starts:
Favorites". Now, while Simple Mode is on and the viewer has not chosen another Up/Down list since switching it on, Up/Down
switch to Favorites as soon as **two or more favourites that work** exist (not blocked, not marked "not working right
now"), and the viewer is told once: "Up/Down now goes through your favorites" (the shared message reads "Changing
channels now goes through your favorites"; the TV words it with its own keys). A list the viewer picks (OK in another
list, the guide, Settings › General) is kept. Turning Simple Mode off still returns to the list used before. D31's
fallback applies the other way: favourites Up/Down cannot use make them go through all channels. The rule is in the
shared `WatchViewModel` (`observeFavoritesInSimpleMode`), so phones in Simple Mode get it too. *Trade-off:* the switch
can happen while the viewer is busy in the channel list; the list on screen does not change (D6), only the message says
so.

### D45 — During the automatic skip's countdown the first press only stays (2026-12-08, TV review 5)
"Press any button to stay" overpromised: the press cancelled the countdown and also did its usual job (Right opened
Options, Up changed channel). Now, while the countdown is on screen, the **first press of any button (and Back) only
cancels it**: it is consumed together with its repeats and release (`KeyGate`), and the "not working" panel stays.
Android's own keys (volume, Home, power) are not taken. With an overlay open the countdown is not visible, so a press
there still cancels it and does its job. *Trade-off:* a viewer who presses Up to move on must press it twice during the
countdown.

### D46 — The guide shows whole rows sized from its type (2026-12-08, TV review 5)
At 1080p and Normal text the guide showed 2.75 rows, the focused last row sat in the overscan band and slivers of the
row above peeked out under the time header. Now: no header subtitle (the list button names the list; the summary names
the day when it is not today); rows are as tall as a programme title and its time in the current type, with the focused
cell's ring inside the row; the grid is exactly as many **whole rows** as fit above the safe area; scrolling keeps the
cursor a row above the last one on screen and, moving up, a row below the first (`GuideLayout.firstVisibleRow`). The
summary keeps one description line, and only when the guide has descriptions. A cell too narrow for its whole time
range shows no time instead of "2:07 AM –" or "1:"; the compact summary (Simple Mode, Extra large, 640 × 360 dp) writes
"time · title · channel", time first, on up to two lines under reduced motion, so the full title and time are always
readable. Seen on the emulators (960 × 540 dp at 1080p and at 720p): 4 rows at Normal text and in Simple Mode (Large),
3 at Extra large. *Trade-off:* the summary has one description line (the details dialog has the whole text), and at
Extra large the guide shows one row fewer than before (that fourth row was in the overscan band).

### D47 — Dialogs open on a harmless button; Exit is never one stray press away (2026-12-08, TV review 5)
Channel info opened on its favourite toggle; it now opens on **Close**, the first button of its first row (it stays near
the top when the dialog scrolls at Extra large text). The exit dialog stacks **Keep watching** above **Exit** (Right
reaches nothing; Exit is one Down away) and ignores the arrows for 0.5 s after it opens (`ExitDialogKeyGuard`), so a
press meant for the picture never lands on Exit. In high contrast the focused button is near-white, and a primary button
filled in the accent at rest looked selected too: on TV an unfocused primary button is now outlined, so only the focused
button is filled (phones keep filled primary buttons; they have no focus).

### D48 — On TV only the focused button is filled (2026-12-08, review 5 re-check)
A primary button filled in the accent at rest looked chosen next to the focused one: in high contrast first (review 5,
then outlined there), and in normal contrast on the exit dialog in the re-check, where an outlined "Keep watching" still
looked selected while Exit had focus — a risk of leaving the app by mistake. On TV an unfocused primary button now rests
like any other button (quiet fill, plain text) and takes the accent fill only while focused, in every contrast mode.
Touch screens have no focus, so phone primary buttons stay filled.

### D49 — Swipes on the phone's picture are the viewer's choice (2026-12-23, issue #1)
*Settings › Touch gestures* has two choices: **Swipe up or down** (change channel, channel list and guide, or nothing)
and **Swipe left or right** (nothing, or change channel: left = next, right = previous, like turning a page). Defaults
are unchanged, so nobody's phone behaves differently after the update. The older on/off setting (`swipeToZap`) is only
read until the viewer chooses (`AppSettings.upDownSwipe()`), so "off" stays off. Left and right are the ones on the
screen and are not mirrored for right-to-left languages. The left-edge swipe in full screen keeps opening the channel
panel, Android's own Back and Home gestures always win, and a plain tap near the screen edge still shows the controls.
TalkBack, which cannot swipe on the picture, gets the same four actions in its actions menu.

### D50 — Xtream accounts and Stalker portals are sources next to playlists (2026-12-23, issue #1)
A source has a type (`SourceType`: M3U, XTREAM, STALKER). An account type implements `AccountSourceClient` (check what
was typed, sign in, load the live channels, make a link); refresh, sanity checks, merging, numbering, favorites and
parental locks are the ones playlists use, so an account behaves like any other list. Adding an account signs in first:
a typing mistake is reported at the field it concerns and nothing is saved. Live channels only, no films or series.
- **The viewer's own account only.** TellyBari names, suggests and includes no provider, and has no generator or scanner
  for MAC addresses. Portals only answer set-top boxes, so requests to them carry the usual box browser name (as Kodi's
  client does); no serial number, device id or signature is made up, and a portal that insists on one refuses the login.
- **Links that expire.** A Stalker portal hands out a link per start. The player asks a `StreamResolver` for it before
  every open and every retry, inside the attempt's connect timeout; all other streams keep the direct path unchanged.
- **Xtream uses .ts**, and .m3u8 only when the account allows nothing else: one connection that ends with the channel,
  which matters for accounts limited to one connection.
- **Redirects.** Xtream servers may redirect to another host (providers spread load that way); the login is never added
  to the new address. A Stalker portal may only redirect within its own host, because the MAC address and token are
  headers of every request (another port of that host is fine: cookies are not kept apart by port either). https → http is
  refused for both. For the *streams* of an account typed with https (the first link, redirects, and everything a playlist of
  its server leads to) only unencrypted requests that contain the user name, password or MAC address are refused: many servers hand an encrypted request over to a plain one with a ticket,
  and those channels should play.
- **Logins stay on the device**, in the app's private database in plain text like the logins inside playlist links
  (Android backup is off). They are never logged or shown again: screens show the kind, the host and the user name or MAC
  address, and guide addresses show the host only. The app's own backup file contains them, or restoring on another
  device would be useless; both apps say so next to the export button.
- **Nothing is sent for an account that is switched off**, not even for its guide or for a favorite of it. Switching off or
  deleting wins over a refresh that is running: whether the source is still wanted is checked in the transaction that
  stores the result. Every start and every retry of an account's stream asks first whether the account is still on.
- **Censored portal channels have an identity of their own** (`adult:` and a hash of host and channel). Otherwise they could become a second
  stream of an ordinary channel with the same guide id or name, without the category the parental lock looks at. For the
  same reason an error in place of the category list fails the refresh instead of counting as "no categories".

### D51 — Database version 2, and how the schema changes from now on (2026-12-23)
Accounts needed new columns, the first schema change since the release. There is no destructive fallback: every change has
a migration in `Migrations.kt` and a test that starts from the exported older schema (`MigrationTest`), because a wiped
database would lose favorites. Released migrations are never edited.

### D52 — Limits for what a playlist may bring along (2026-12-23)
A public list declares 101 guide files, one of them 200 MB, and each was downloaded at every guide refresh: at most 8 per
playlist are used now, in the order declared, and surplus ones stored by older versions are removed. Links to web pages of
video sites (YouTube, Twitch, Dailymotion) cannot be played and showed up as dead channels: they are skipped at import.
Links to media files or .m3u8 on any host are not affected. Import rules have a version (`IMPORT_RULES_VERSION`): lists
imported by an older version are imported once more in full, or an unchanged file would keep the old result.

A stream that two sources list is one stored row. It goes with the source imported last, so after such a source is deleted
or switched off the others are imported again in full (they forget their validators). Once two sources have shared a stream
this happens at every later deletion, needed or not; a table of owners would be exact, but the case is rare and an import
takes seconds.

