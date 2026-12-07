# Contributing to TellyBari

Thanks for helping! TellyBari is GPL-3.0 and welcomes issues, translations and pull requests.

1. Read `AGENTS.md` — it holds the project rules (remote-first, never fabricate data, privacy, no
   nonfunctional UI) and module boundaries.
2. Build: JDK 21+, Android SDK with platform 37.2. `./gradlew assembleDebug`.
3. Test before sending changes: `./gradlew test lintDebug` (and instrumentation tests where relevant).
4. Keep pull requests focused; one topic per PR, with a clear description and screenshots for UI changes
   (TV and phone).
5. Strings go in `strings.xml` with a Bengali translation in `values-bn` (or ask for help translating).
6. Do not add analytics, ads, tracking or proprietary SDKs. Do not add channel sources that bypass DRM,
   access control or geo-restrictions.

## Translations
Shared strings: `core/ui/src/main/res/values/strings*.xml`. Feature strings: `feature/*/src/main/res/values`.
Add a `values-<lang>` folder and list the locale in `app/src/main/res/xml/locales_config.xml` and
`localeFilters` in `app/build.gradle.kts`.
