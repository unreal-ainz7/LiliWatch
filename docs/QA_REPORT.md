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

- The project owner confirms authorization to use Anime-Sama for search and
  catalog in this project. This QA pass did not independently verify the scope
  or terms, and does not infer that it covers online playback or wider
  distribution. No connector expansion or access-control bypass was added.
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

## Search reliability follow-up — December 17, 2026

- Fixed a completion race where a slower optional TMDB lookup could finish
  after a terminal search state and its matching results would be omitted.
  Final states now include the completed TMDB response; TMDB-only candidates
  remain `NOT_VERIFIED` for Anime-Sama.
- Catalog search results are no longer associated with one of multiple
  similarly titled Kitsu works unless the best catalog-title score leads the
  next candidate by at least 12 points. Ambiguous candidates stay
  `NOT_VERIFIED`.
- Kitsu non-success HTTP responses now use a typed exception so search errors
  retain `HTTP` and the response status instead of being labeled as network
  failures.
- Added four focused regression tests for late TMDB responses on empty and
  failed Kitsu searches, ambiguous catalog-to-Kitsu matches, and HTTP 429
  classification.

### Validation

- `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`: **BUILD SUCCESSFUL**.
- `git diff --check`: **PASS**.
- Installed the debug APK on the connected Android TV and confirmed
  `MainActivity` resumed. D-pad events opened Search; `JJK` returned eight
  metadata candidates, but Anime-Sama availability was not confirmed in this
  smoke test.
- ADB text injection turned a longer English query into malformed text under
  the TV's AZERTY layout. It was excluded from search-engine conclusions; the
  actual on-device AZERTY keyboard flow still needs a manual check.
- No `FATAL EXCEPTION` or app ANR was present in the inspected logcat window.
- No real-provider query was used to validate the synthetic timing and
  ambiguity regressions; those are covered by deterministic unit tests.

## Search grouping and TV follow-up — December 17, 2026

- Removed the repository's local shortlist limits for Kitsu candidates,
  Anime-Sama verification candidates, and parsed catalog results. Results are
  still bounded by what each provider returns.
- Exact duplicate Kitsu records are grouped only when normalized title,
  release year and subtype agree. Explicit season, film, recap and subtitle
  continuations may also group under a common title; ambiguous same-name
  records without that evidence remain separate. The most popular Kitsu record
  supplies the primary title and metadata.
- Multiple Anime-Sama entries are grouped under a uniquely matched Kitsu
  identity and retained in the cache. Ambiguous identities remain separate.
- Search displays Anime-Sama-confirmed candidates first. Other Kitsu/TMDB
  matches are available through a separate disclosure and are not represented
  as catalog-confirmed.
- Ratings combine Kitsu and TMDB values when both provide ratings. Kitsu's
  `userCount` is treated as a popularity weight, not a verified vote count.
- The local Media3 player exposes embedded subtitle-track selection and
  configurable 5/10/30-second seek intervals. The episode-selection route
  passes no video URL or provider result to a player; online playback remains
  unconfigured and is not inferred from catalog availability.

### Validation

- `.\gradlew.bat :app:testDebugUnitTest :app:compileDebugKotlin :app:assembleDebug`:
  **BUILD SUCCESSFUL**. This includes regression coverage for uncapped results,
  progressive verification, exact duplicate grouping, explicit JJK franchise
  grouping, ambiguous same-name protection and grouped cache entries.
- `git diff --check`: **PASS**.
- Installed the debug APK on `192.168.137.196:5555`; D-pad navigation opened
  Search, and an ADB-injected `JJK` query returned one confirmed
  `Jujutsu Kaisen` card instead of the earlier list of 12 separately displayed
  metadata matches.
- Opened that result on the TV: the details page showed four catalog sections;
  season 1 loaded 24 episodes and the season row included three seasons and a
  film.
- Selected an episode and confirmed the expected “Aucune source vidéo
  détectée” state. This is not a provider-search failure: the current route
  does not detect a video URL or connect the selected episode to Media3.
- No `FATAL EXCEPTION` or app ANR appeared in the inspected logcat window.
- Actual AZERTY typing and SAF local-file playback with embedded subtitles
  remain unverified.

## Anime-Sama playback provider restoration — December 17, 2026

- Restored the reader-list and resolution flow from the project backup, using
  the shared `AnimeSamaHttpClient` for its timeout, retry, request-spacing and
  cancellation behavior.
- The provider validates the selected season route, episode index, reader
  reference and returned HTTP(S) URL. Direct `.mp4`/`.m3u8` sources go to
  Media3; when no direct media URL is exposed, the real resolved reader page
  is opened in WebView. It does not fabricate a URL or bypass an access control.
- The TV selection UI now exposes source loading, real readers, no-source and
  failure states, retry controls, known language and local SAF playback.
- Added provider tests for reader parsing and empty slots, invalid input,
  empty sources, parse/HTTP failures, direct media, reader-page fallback,
  invalid resolved URLs and coroutine cancellation.
- `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`:
  **BUILD SUCCESSFUL**. `git diff --check`: **PASS**.
- Installed the debug APK on the TV at `192.168.137.3:5555`. The BLEACH
  details, season and episode screens loaded; the selected season listed 366
  episodes.
- Selecting episode 1 opened the reader screen with three Anime-Sama sources,
  each labeled VOSTFR. The D-pad selected the first reader; it opened Media3,
  whose controls showed 1080p, a duration of 23:04 and a position advancing
  to 00:56. Back returned to the reader list.
- The video area was black in the captured screen. Media3 playback progress
  was observed, but visible video frames were not confirmed; this is not a
  verified visual playback result. No `FATAL EXCEPTION` or app ANR appeared
  in the inspected logcat window.
- The authorization scope is based on the project owner's statement that it
  covers the returned Anime-Sama reader sources; it was not independently
  verified. No Streambert source list was integrated.

## Reader-domain details — December 17, 2026

- Each reader row now includes an on-demand `Infos` action. It resolves only
  the requested reader and identifies the actual returned host as either a
  direct video stream or a web player. The UI displays only the host, not URL
  paths or query parameters, and reuses the resolved target if launched.
- Unit tests cover host extraction, target type and invalid targets.
- `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`:
  **BUILD SUCCESSFUL**. `git diff --check`: **PASS**.
- TV verification of the new action remains pending: ADB could not reconnect
  to `192.168.137.3:5555` during this run. The on-device display and D-pad
  focus for the `Infos` action are not yet confirmed.
