# Privacy

TellyBari is built to know as little about you as possible.

## What TellyBari does not do
- No advertisements, analytics, telemetry, crash reporting services or tracking SDKs.
- No accounts, sign-in or cloud sync. There is no TellyBari server.
- Your viewing history, favorites and settings are never sent anywhere by TellyBari.
- Android auto-backup to the cloud is disabled.

## What stays on your device
Channel list cache, program guide cache, favorites and favorite groups, recently watched channels,
hidden/blocked channels, custom channel numbers, settings and (if you set one) a salted hash of your
parental PIN. Uninstalling the app deletes all of it. You can export it yourself to a backup file you choose.

## Network connections TellyBari makes
| When | To | Why |
|---|---|---|
| First launch and about once a day | `iptv-org.github.io` | Download the public channel list (and optional language metadata) |
| About twice a day (if the guide is on) | The XMLTV guide address named by the channel list (currently `epg.kanya.io`) and any guide sources you add | Program guide |
| When you watch a channel | That channel's own streaming servers | The video itself |
| When lists show channel logos | The logo image hosts named in the channel list | Logos (cached on the device) |
| Only if you add them | Your own playlist / guide addresses | Your sources |

Every one of these servers necessarily sees your IP address and the time of the request, like any website.
Channel providers can see which channel you are watching because you are streaming it from them.
TellyBari cannot prevent that and does not hide it.

## Permissions
- `INTERNET`, `ACCESS_NETWORK_STATE` — download lists and streams, notice when the connection returns.
- `POST_NOTIFICATIONS` — only for program reminders you set; asked the first time you set one.
- No location, contacts, camera, microphone, storage or phone permissions.
