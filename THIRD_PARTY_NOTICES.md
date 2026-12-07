# Third-party notices

TellyBari is licensed under the GNU General Public License v3.0 (see `LICENSE`). It includes the following
open-source components in the distributed APK. All of them are licensed under the
**Apache License, Version 2.0**, which is compatible with GPL-3.0 for distribution as part of a GPL-3.0 work.

Reviewed 2026-12-07 from the `releaseRuntimeClasspath` of `:app` (209 artifacts).

| Component | Group / artifacts | Licence |
|---|---|---|
| Android Jetpack (AndroidX): Activity, Annotation, AppCompat (transitive), Arch Core, Collection, Compose (UI, Foundation, Animation, Material 3, Runtime), Core, Core Splashscreen, DataStore, Emoji2, Lifecycle, Navigation, Profile Installer, Room, SQLite, Startup, Tracing, TV Material, TV Provider, Window, WorkManager and their transitive modules | `androidx.*` | Apache-2.0 |
| AndroidX Media3 (ExoPlayer, HLS, DASH, OkHttp data source, Session, UI Compose) | `androidx.media3` | Apache-2.0 |
| OkHttp, Okio | `com.squareup.okhttp3`, `com.squareup.okio` | Apache-2.0 |
| Coil 3 (image loading) | `io.coil-kt.coil3` | Apache-2.0 |
| Kotlin standard library, kotlinx.coroutines, kotlinx.serialization | `org.jetbrains.kotlin`, `org.jetbrains.kotlinx` | Apache-2.0 |
| JetBrains Compose Multiplatform runtime pieces (transitive via Coil) | `org.jetbrains.compose.*`, `org.jetbrains.androidx.*` | Apache-2.0 |
| Guava (transitive via Media3), Accompanist drawable painter (transitive via Coil) | `com.google.guava`, `com.google.accompanist` | Apache-2.0 |
| JetBrains annotations, JSpecify | `org.jetbrains`, `org.jspecify` | Apache-2.0 |

## Fonts and artwork
- The app uses the device's system fonts (Roboto / Noto); no font files are bundled.
- The TellyBari wordmark is drawn from outlined glyphs of **Montserrat SemiBold** (SIL Open Font License 1.1).
  Only vector outlines are included; the font file itself is not distributed.
- All icons, the logo and launcher/banner artwork are original works created for TellyBari (GPL-3.0, see
  `branding/README.md`).

## Data
- The default channel list is provided by **IPTV-org** (<https://github.com/iptv-org/iptv>), released under
  The Unlicense. TellyBari downloads it at run time; IPTV-org is not affiliated with TellyBari.
- Program guide data is downloaded at run time from the XMLTV address declared by the channel list. TellyBari
  does not redistribute guide data.
- Small excerpts of the public IPTV-org playlist and a guide are included as unit-test fixtures only.

## Test-only dependencies (not in the APK)
JUnit 4 (EPL-1.0), Robolectric (MIT), Roborazzi (Apache-2.0), Turbine (Apache-2.0), kxml2 (MIT-style),
AndroidX Test (Apache-2.0), OkHttp MockWebServer (Apache-2.0).

The full Apache License 2.0 text: <https://www.apache.org/licenses/LICENSE-2.0>.
