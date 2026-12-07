# Contributing to TellyBari

Thanks for helping! TellyBari is GPL-3.0 and welcomes issues, translations and pull requests.

1. Read `AGENTS.md` — it holds the project rules (remote-first, never fabricate data, privacy, no
   nonfunctional UI) and module boundaries.
2. Build: JDK 21+, Android SDK with platform 37.2. `./gradlew assembleDebug`.
3. Test before sending changes: `./gradlew test lintDebug` (and instrumentation tests where relevant).
4. Keep pull requests focused; one topic per PR, with a clear description and screenshots for UI changes
   (TV and phone).
5. Strings go in `strings.xml` in English. Translations (Bengali in `values-bn`, or any other language) are welcome but
   optional; a missing translation falls back to English.
6. Do not add analytics, ads, tracking or proprietary SDKs. Do not add channel sources that bypass DRM,
   access control or geo-restrictions.

## Release notes for viewers

Every push to `main` becomes a release, and the app's update popup shows "What's new" to viewers — many of them
elderly. Those lines come only from commit trailers written in plain words, never from commit subjects:

```
tv: keep the last row clear of the screen edge

Release-note: Nothing is cut off at the bottom of the TV screen any more.
Release-note-bn: টিভির পর্দার নিচে আর কিছু কাটা পড়ে না।
```

`Release-note-bn:` (Bengali) is optional; without it Bengali viewers see the English line. Add them only for changes a
viewer would notice. A release without any `Release-note:` trailer shows no "What's new"
section. The full list of commit subjects still goes on the GitHub release page.

The popup shows at most 8 lines, newest commit first (and about 600 characters). When a push carries many notes, end it
with a short summary commit (`git commit --allow-empty`) whose trailers list the 4–8 most important changes, most
important first.

## Translations
Shared strings: `core/ui/src/main/res/values/strings*.xml`. Feature strings: `feature/*/src/main/res/values`.
Add a `values-<lang>` folder and list the locale in `app/src/main/res/xml/locales_config.xml` and
`localeFilters` in `app/build.gradle.kts`.
