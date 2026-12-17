# QA report

Date: 2026-12-15  
Repository: `C:\Users\Shadow\Documents\LiliWatch`  
Branch at start: `main`, commit `ebafbae` (`origin/main` matched). The worktree
was clean before this implementation.

## Changes validated

- Unknown synopsis and release year remain absent instead of using fabricated
  strings or the year `0`.
- Details no longer display an episode count that only includes currently
  loaded episodes.
- A catalog detail page with no declared season no longer triggers a guessed
  `Saison 1` URL. A deterministic test asserts that only the declared detail
  URL is requested.
- The sample MP4 route and undocumented Anime-Sama stream resolver are removed.
- A user-selected `content://` video URI can be sent to Media3 using the
  Storage Access Framework. There is no directory scan or persistent URI grant.
- Library and search-history writes use a composition-owned coroutine scope.
- User search terms are no longer included in connector logs.

## Automated checks

Command run with Android Studio JBR configured as `JAVA_HOME`:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

Result: **BUILD SUCCESSFUL**. Unit tests and debug APK assembly passed; Gradle
reported 46 actionable tasks, 11 executed and 35 up to date.

`git diff --check`: **PASS**. Git emitted only line-ending conversion warnings
for two files; no whitespace errors were reported.

The test suite includes coverage for absent metadata values and for refusing
to infer a season URL when the catalog page declares none.

## Device and performance checks

- `adb devices -l` returned no attached devices. No emulator or physical-TV
  validation was performed for this change.
- SAF picker focus, local URI playback, D-pad behavior and video rendering
  remain unverified on an Android TV.
- No launch, search-latency, scrolling, memory or playback performance
  measurements were collected.

## Remaining risks and work

- The catalog connector's terms/authorization have not been independently
  verified; no connector expansion or access-control bypass was added.
- No authorized online playback provider is configured. The removed
  Anime-Sama stream resolver must not be reintroduced without documented
  authorization and policy review.
- Cross-provider identity mapping, its Room migration, library restoration
  after process death, watchlist states and episode progress remain
  unimplemented.
- The initial Anime-Sama domain check still gates application entry; offline
  startup and local playback without that initial check need a separate
  lifecycle review.
- A successful build does not verify physical-TV focus or local-file playback.

## TMDB configuration and discovery follow-up

- TMDB credentials are configured per user in Settings, validated before save,
  encrypted locally with Android Keystore, and read dynamically. Kitsu remains
  usable with no TMDB key.
- The Catalogue screen now loads Kitsu trending, popular, top-rated,
  current-season, recently-updated, upcoming and genre shelves. Optional TMDB
  discovery is filtered to Japanese animation; Anime-Sama availability remains
  a separate status.
- Search results are progressive across Kitsu/TMDB and retain the prior result
  cards during the next query's loading phase.
- When Kitsu is unavailable, successful Anime-Sama search results remain
  visible after bounded detail verification. Provider errors now retain
  network/timeout/HTTP/parsing categories; an Anime-Sama alias retry is skipped
  after a connection failure.
- Episode cards display source-provided thumbnails and summaries when
  available. Kitsu episode metadata is used first; configured TMDB episode
  details provide fallback titles, overviews, stills and runtimes.
- Validation command:

  ```powershell
  .\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug
  ```

  Result: **BUILD SUCCESSFUL**. Focused tests cover TMDB validation response
  classes, Kitsu discovery parsing/ranking, conservative TMDB anime filtering,
  fast TMDB search results arriving before Kitsu, and Kitsu/TMDB episode
  metadata parsing, as well as preserving Anime-Sama results when Kitsu fails
  and avoiding an unnecessary repeat after Anime-Sama connectivity failure.
- The latest debug APK was installed on the connected Android TV and
  `MainActivity` was confirmed foregrounded. This verifies launch only; the new
  Catalogue and Settings screens were not navigated end-to-end on the TV. No
  live authenticated TMDB request was run; configure the key in app Settings
  to exercise the runtime path.
- No performance profile was captured. Physical-TV D-pad focus and the
  configured-key network path remain unverified.
