# Research and provider matrix

Reviewed: 2026-12-15. This is a technical inventory, not legal advice. Verify
provider terms again before distribution or adding requests.

| Provider/project | Capability | Access, limits and terms | License/maintenance | LiliWatch decision |
|---|---|---|---|---|
| Kitsu | Anime search, genres, ratings and trending/popular/top-rated/seasonal/recent/upcoming discovery shelves; episode artwork remains optional. | The app uses the public JSON:API endpoint. The legacy [Apiary reference](https://kitsu.docs.apiary.io/) returned HTTP 403 during this review. The [Hummingbird API docs repository](https://github.com/hummingbird-me/api-docs) says docs are being converted to OpenAPI; the [published docs](https://hummingbird-me.github.io/api-docs) are a reference lead, not provider terms. Current authentication, limits, caching and reuse terms remain unverified. | No client library or dataset copied. | Implemented for bounded metadata/search/discovery requests. Keep requests bounded; confirm terms before public distribution or increasing use. |
| AniList | GraphQL anime records, relations, characters, staff, recommendations, airing and seasonal fields. | [Official API docs](https://docs.anilist.co/) and [rate limits](https://anilist.gitbook.io/anilist-apiv2-docs/docs/guide/rate-limiting.md). The documentation states a normal limit of 90 requests/minute and a temporary degraded limit of 30/minute; observe response headers and `Retry-After`. [Authentication documentation](https://anilist.gitbook.io/anilist-apiv2-docs/docs/guide/auth.md) covers OAuth for authenticated requests. Usage terms and field-level caching/attribution still need review before integration. | No client library copied. | Deferred. Benchmark a fixed anime query corpus against Kitsu first; do not add provider fan-out yet. |
| TMDB | Optional search/discovery of Japanese animation TV series, metadata and episode stills. | [Application authentication](https://developer.themoviedb.org/docs/authentication-application) uses an API key or Bearer read token. [Rate limits](https://developer.themoviedb.org/docs/rate-limiting) notes an approximate upper range and says limits can change. [API terms](https://www.themoviedb.org/api-terms-of-use) require attribution, limit caching to six months, and require a separate written agreement for commercial use. | No TMDB SDK/library copied. | Each user configures a key in Settings; it is encrypted locally with Android Keystore and read dynamically. Kitsu remains functional without it. TMDB records are supplemental and never establish catalog availability. Confirm attribution and terms before release; a public client cannot fully protect credentials on a compromised device. |
| manami-project/anime-offline-database | Cross-provider anime IDs and title metadata. | A downloadable dataset; not an API. | [Repository](https://github.com/manami-project/anime-offline-database) reports archival on 2026-07-04; its [license](https://github.com/manami-project/anime-offline-database/blob/2026-27/LICENSE) is ODbL-1.0. Redistribution and database attribution/share-alike obligations need review. | Rejected for now: archived status and ODbL compliance work are not justified before live-provider benchmarking. Do not bundle the dataset. |
| Streambert | UX reference for progressive discovery only. | Not a provider or source of playback data. | [Repository](https://github.com/truelockmc/streambert) identifies [GPL-3.0](https://github.com/truelockmc/streambert/blob/main/LICENSE). Its README describes streaming/downloading functionality. | Reference interaction principles only. No code, backend, stream extraction or assets copied. |
| Android TV / Compose | D-pad navigation, screen layout, accessibility and playback guidance. | [Official Android TV documentation](https://developer.android.com/training/tv), including adaptive UI, accessibility and playback guides. | AndroidX libraries are already used by the app. | Implemented natively with Compose for TV. Continue validating on a physical TV; unit tests do not prove focus behavior. |
| Anime-Sama catalog | Existing search/detail/season parser. | Terms have not been verified; no written authorization is available in the repository. Do not increase request volume or add bypass behavior. Existing shared-client serialization, timeouts and minimum request spacing remain in place. | No third-party code copied. | Existing catalog search remains; guessed season routes were removed. The undocumented stream resolver was removed and no playback extraction is implemented. |

## Search architecture reference

[DarkFlix-TV](https://github.com/Darkainz/DarkFlix-TV) is an MIT-licensed
Android TV project whose search flow was reviewed as an authorized design
reference. LiliWatch adopts the general ideas of typed provider failures,
visible partial results, avoiding redundant retries after connectivity failures,
and falling back to successful Anime-Sama results when metadata lookup fails.
Its implementation and UI are not copied; Anime-Sama remains LiliWatch's
catalog source and provider verification is kept separate from Kitsu metadata.

## Benchmark gate for additional metadata providers

Before adding another provider, run the existing deterministic corpus against
Kitsu and the candidate provider. Compare exact/alternate-title recall,
precision, ambiguous-title handling, response latency, errors, request count and
metadata completeness. Keep each provider's errors separate from a genuine
empty result. Do not auto-merge records from title similarity alone.

## Sources not evaluated for integration

Jikan/MyAnimeList, AniDB, Shikimori, Anime-Planet and other candidate APIs or
datasets are not currently integrated. Their current policies, access methods,
attribution and maintenance status have not been independently verified here;
no integration decision should be inferred.
