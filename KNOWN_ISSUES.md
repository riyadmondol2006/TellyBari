# Known issues

What is not implemented, not reliable, or only partly tested. Controls for anything listed as not implemented are not
shown in the app (AGENTS.md rule 6).

## Phone / tablet interface (`:feature:mobile`)

### Not shown on mobile
- **Remote control** settings section: TV only (D-pad / number keys).
- **Layout density** (`AppSettings.density`): the phone lists have no compact variant yet, so the setting is hidden.
- **Check channels in the background** (`AppSettings.backgroundValidation`): not implemented by the data layer yet,
  so the switch is hidden.
- **Number entry**: no on-screen number pad on phones (channel numbers can still be searched in Channels).

### Behaviour worth knowing
- **Channel logos from `i.imgur.com` timed out on the test phone's network** (30 s OkHttp read timeout; the same
  URLs loaded in under 1 s from a computer on the same LAN; cause not determined). Plates stay empty until the
  timeout, then the monogram appears. A shorter timeout for logo requests (app-level Coil/OkHttp configuration,
  owned by `:app`) would shorten the empty period.
- **Search shows at most 200 results** (`SearchViewModel.MAX_RESULTS`); the count line then reads "200 channels".
- **Snackbars cover the bottom rows of a list for ~4 s** (Material behaviour); a tap there hits the snackbar.
- **Changing the app language recreates the activity** (per-app locale, MainActivity), so the stream restarts once.
- **After leaving fullscreen while the phone is sideways the screen stays portrait** until the phone is held upright
  or the user leaves Live TV (deliberate, so it does not jump straight back into fullscreen).
- **Phone held sideways on Channels / Guide / Favorites**: rail + mini player leave about 2–3 rows of content.
- **A message triggered from inside a sheet** (for example "Reminder set") appears under the sheet's scrim.
- **Guide clock labels**: the guide uses the device clock; screenshot tests therefore compare with a 2 % tolerance.

### Not tested on a real device (see docs/mobile-ui.md › Testing)
- TalkBack (labels/semantics were checked with `uiautomator dump` only).
- The volume edge gesture (brightness was tested).
- Writing and restoring an actual backup file (both file pickers were opened and cancelled).
- Tablets and foldables (Robolectric screenshots only), multi-window, Android 8–11 (the `onUserLeaveHint`
  picture-in-picture path), hardware keyboard / D-pad on phones.
