# LiliWatch architecture

Reviewed: 2026-12-17. Describes the checked-out project, not the intended end
state.

## Runtime structure

- **UI:** Kotlin and Jetpack Compose for TV. Screens are under
  `app/src/main/kotlin/com/liliwatch/tv/ui/`.
- **Navigation/composition root:** `Navigation.kt` creates the providers,
  Room database, route stack and application state. Network and library work
  are still substantially coordinated here; there is no application-wide
  ViewModel/use-case layer.
- **Search:** `AnimeSearchRepository` runs Kitsu discovery, optional TMDB anime
  search, Anime-Sama catalog lookup and direct slug verification concurrently.
  It emits progressive candidates with separate `AnimeCatalogAvailability`
  states. Explicit season/film title variants can share one popular Kitsu
  identity; ambiguous same-name works are not merged on title alone. Search
  presents confirmed Anime-Sama entries first and keeps other matches
  accessible separately. Query results and catalog mappings are stored
  through `RoomAnimeSearchCache`.
- **Metadata:** `KitsuMetadataProvider` supplies search results, genres, ratings,
  seasonal fields, episode titles/synopses and episode artwork.
  `TmdbMetadataProvider` reads a user-configured API key at request time and
  optionally supplies Japanese-TV anime metadata, trending titles, episode
  stills, titles and overviews. Metadata is enrichment, not proof of catalog or
  playback availability.
- **Discovery:** `AnimeDiscoveryRepository` loads Kitsu trending, popular,
  top-rated, current-season, recently-updated, upcoming and genre shelves in
  parallel. Partial provider failures do not hide successful shelves. TMDB
  trending is supplemental and only available when a user configures a key.
- **Credentials:** `TmdbApiConfigurationRepository` validates and updates the
  runtime key; `EncryptedTmdbApiKeyStorage` encrypts it with AES-GCM and an
  Android Keystore key in `noBackupFilesDir`. No compile-time TMDB key is used.
- **Catalog:** `AnimeSamaHtmlConnector` parses search, detail, season and
  episode references. Its requests use the shared `AnimeSamaHttpClient`, which
  serializes calls, applies timeouts and retains the configured minimum spacing.
- **Playback:** `AnimeSamaPlaybackProvider` lists the real reader references
  declared by the selected Anime-Sama season page, resolves the selected
  `lien:` reference using the saved provider flow, and returns a validated
  direct media URL or the actual reader page. Direct `.mp4`/`.m3u8` sources go
  to Media3; reader pages go to WebView. The provider reuses the shared
  `AnimeSamaHttpClient`, including cancellation, timeouts, retries and request
  spacing. Local videos remain a separate user-selected SAF → Media3 path.
  Online playback has not yet been verified on the TV.
- **Persistence:** Room schema version 3 stores favorites, viewed-anime
  history, expiring catalog/search cache payloads and recent search terms.
  Migration paths 1→2→3 are non-destructive. Watchlist statuses, episode
  progress and cross-provider identity mappings are not yet persisted.

## Search flow

1. The search screen debounces input and calls `AnimeSearchRepository`; it keeps
   the last result cards visible during the next query's debounce/loading phase
   and labels them as previous results.
2. Kitsu metadata, optional TMDB search, catalog text search and direct slug
   checks run as separate attempts. Fast TMDB results can appear while Kitsu is
   still searching, and Kitsu candidates can appear while catalog verification
   is pending.
3. Catalog availability is represented separately from discovery results;
   failed verification is not a successful empty result.
4. If Kitsu fails but Anime-Sama search succeeds, the repository keeps the
   detail-verified Anime-Sama results instead of replacing them with an
   empty/error screen. Every entry returned by the catalog search is verified
   sequentially with progressive state updates; no app-level result shortlist
   is applied. Provider failures retain a typed category for network, timeout,
   HTTP and parsing feedback.
5. A confirmed catalog entry is opened by its actual returned slug/URL. Details
   and seasons load on demand; episode artwork is optional enrichment.
6. Final search states wait for the optional TMDB search to finish, so a late
   metadata response is not dropped. TMDB-only candidates remain
   `NOT_VERIFIED`; TMDB metadata never establishes Anime-Sama availability.
7. Search history is written to Room. Library IDs currently resolve through
   in-memory search results, so library metadata may not be restored after
   process death.

## Data integrity rules

- Unknown synopsis and release year remain absent; they are not represented by
  fabricated text or a sentinel year.
- Do not display a partial episode count as a full-series total. The details
  route initially loads only the first season's episode list.
- Provider failure, empty results and catalog absence are distinct states.
- Kitsu HTTP responses retain their HTTP status and are not reported as network
  failures; timeout and parsing failures remain separately classified.
- A metadata match does not establish catalog availability or video rights.
- An Anime-Sama entry is linked to Kitsu only when normalized titles match
  exactly against a canonical or retained alternative title, the match
  identifies one Kitsu identity, and known content types do not conflict.
  Explicit season/film continuations can be grouped under a series identity;
  ambiguous same-name works remain separate. Verified entries for one identity
  share a details page whose catalog sections are combined.
- Ratings are normalized to 0–10 and shown as stars. Combined ratings use
  Kitsu `userCount` as a popularity weight and TMDB `vote_count` as a vote
  weight; Kitsu does not expose a verified vote count in the current model, so
  those source counts must not be described as equivalent votes.
- The player-selection screen lists only reader references actually found for
  the episode, resolves a source only after the user selects it, and presents
  retry/local-file actions for empty or failed states. Catalog availability
  alone still does not establish playback availability or reachability.
  Media3 local playback can select embedded subtitle tracks and configure seek
  steps.
- Avoid logging user-entered search terms, resolved media URLs or credentials.

## Current gaps

- Internal IDs are provider/catalog-prefixed strings, not a unified persistent
  LiliWatch identity with provenance.
- Title-based metadata/catalog matching does not yet retain complete confidence
  evidence or ambiguity state.
- Discovery shelves are loaded on the Catalogue screen; Home still only shows
  verified Anime-Sama results already found in the current session.
- Discovery result caching is process-local, and no refresh schedule or durable
  offline catalog cache is implemented.
- Library references are persisted, but the corresponding anime records are
  not restored after process restart.
- The database has no exported Room schema and the existing migration test is
  not an Android Room migration test.
- Focus restoration and physical-TV D-pad behavior are not covered by automated
  UI tests.

## Dependency boundaries

The existing Gradle dependencies include Compose for TV, Navigation 3, Room,
OkHttp, Jsoup, Coil, Kotlin serialization and Media3. No new dependency is
required for the current data-integrity fixes. New providers, identity
persistence and local-file playback should be introduced in isolated changes
with migration and policy tests.
