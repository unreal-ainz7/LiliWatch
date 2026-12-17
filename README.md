# LiliWatch

LiliWatch is an Android TV anime discovery and library prototype built with Kotlin and Jetpack Compose. Kitsu supplies anime metadata, discovery shelves and episode titles, synopses and artwork when available. TMDB is an optional source for additional metadata, discovery and episode artwork/synopses. The existing Anime-Sama connector parses catalog records and episode references; its terms have not been verified for distribution. No authorized online playback provider is currently configured; user-selected local video files can be opened through SAF and played with Media3.

> This project is a prototype. Catalogue availability and playback depend on the upstream services and may change.

## Requirements

- JDK 17
- Android SDK with API 36
- Android Studio (recommended)

## Build and test

On Windows:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

On macOS or Linux:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Optional TMDB configuration

Each user can configure their own TMDB API key in **Settings → API Configuration → TMDB**. Register for an API key at [the TMDB website](https://www.themoviedb.org/) and consult the [official API getting-started guide](https://developer.themoviedb.org/docs/getting-started). Enter the key on the TV, test it, then save it. A failed validation does not replace a previously saved key; the key can also be removed from Settings.

The key is stored on the device as AES-GCM ciphertext protected by Android Keystore and is excluded from Android backup. It is not injected into the APK, written to plain-text preferences, or logged by the app. It is sent only to TMDB when TMDB requests are made. Device compromise/root access is outside this local-storage protection; a public or commercial client should consider a server-side credential proxy and must follow TMDB's current terms and attribution requirements.

TMDB is optional: Kitsu search and catalog discovery continue to work without a key. Configuration takes effect immediately and persists across app restarts.

## Project layout

- `app/src/main/kotlin/.../data/search/` — Kitsu-to-Anime-Sama search orchestration and Room-backed cache.
- `app/src/main/kotlin/.../data/catalog/` — Anime-Sama catalogue and playback data.
- `app/src/main/kotlin/.../data/metadata/` — Kitsu and optional TMDB metadata.
- `app/src/main/kotlin/.../ui/` — Compose screens and Android TV UI.
- `app/src/test/` — unit tests.
- `app/docs/design/` — player design references.
- `docs/` — current architecture, provider research, identity and playback policy notes.
See [CONTRIBUTING.md](CONTRIBUTING.md) for development and pull request guidance.

Current implementation notes:
[architecture](docs/ARCHITECTURE.md),
[provider matrix](docs/RESEARCH_AND_PROVIDER_MATRIX.md),
[identity mapping](docs/IDENTITY_MAPPING.md),
[playback policy](docs/PLAYBACK_PROVIDER_POLICY.md),
[QA report](docs/QA_REPORT.md).

## License

The LiliWatch source code is licensed under the MIT License; see [LICENSE](LICENSE). Third-party services, trademarks, artwork, and media remain subject to their respective owners' terms and rights.
