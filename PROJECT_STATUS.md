# LiliWatch project status

Updated: December 17, 2026

## Anime-Sama playback provider restoration — December 17

- Restored `AnimeSamaPlaybackProvider` from the project backup and connected
  the episode-selection route to it. It lists only reader references present
  for the selected episode, resolves only the reader the user chooses, and
  validates the returned media/page URL before use.
- Direct `.mp4`/`.m3u8` sources open in Media3; a real reader page with no
  extracted direct source opens in the existing WebView. No substitute URL is
  returned.
- The TV selection screen now shows loading, available sources, empty/error
  states, retry controls, language when known, and the separate local SAF
  option. Network cancellation remains tied to the screen lifecycle.
- Regression tests cover real reader references, blank episode slots, invalid
  URLs/episode numbers, empty sources, parse and HTTP failures, direct media,
  reader-page fallback and cancellation.
- `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`:
  **BUILD SUCCESSFUL**. `git diff --check`: **PASS**.
- On the TV at `192.168.137.3:5555`, BLEACH episode 1 displayed three
  Anime-Sama readers (VOSTFR). Selecting the first opened Media3; its controls
  showed 1080p and a timeline advancing to 00:56 of 23:04. D-pad selection and
  Back to the reader list worked.
- The captured video area was black, so visible video frames are not confirmed
  and visual playback is not claimed. No `FATAL EXCEPTION` or app ANR appeared
  in the inspected logcat window.
- Each reader now has an on-demand `Infos` action that resolves only that
  reader and shows the returned target's host plus whether it is a video stream
  or web player. It does not display URL paths or query parameters; a resolved
  target is reused if the user launches it.
- The latest build and unit tests pass. TV validation of this new detail action
  remains pending because ADB could not reconnect to `192.168.137.3:5555`.
- The project owner reports authorization for direct resolution from the
  Anime-Sama reader sources returned by this flow. No Streambert sources or
  access-control bypasses were added.

## Search reliability follow-up — December 17

- Final search states now wait for the optional TMDB lookup, retaining results
  that arrive after Kitsu or Anime-Sama. TMDB-only results remain explicitly
  unverified against the catalog.
- Catalog-to-Kitsu association requires a clear title-score lead; equally
  plausible works remain `NOT_VERIFIED` instead of being assigned by release
  year.
- Kitsu HTTP responses preserve their HTTP status and are classified separately
  from connection, timeout and parsing failures.
- Regression tests cover delayed TMDB results, ambiguous catalog titles and
  Kitsu HTTP status classification.
- Search results now group explicit season/film title variants under the most
  popular matching Kitsu title, while keeping ambiguous same-name works apart.
  Search shows Anime-Sama-confirmed entries first; other matches remain
  available behind an explicit disclosure instead of crowding the results.
- On the connected TV, `JJK` now produces one confirmed `Jujutsu Kaisen` card.
  Its details expose four catalog sections and 24 episodes in season 1.
- Selecting an episode still cannot start online playback: the selection route
  has no video-source detection or URL to pass to a player. Media3 playback
  remains available for user-selected local files only.
- The latest unit tests, Kotlin compilation, debug APK assembly and TV smoke
  test passed. The TV capture shows the confirmed result and the explicit
  no-video-source state; no crash or ANR appeared in the inspected logs.
- An earlier smoke test returned eight metadata candidates for `JJK` without
  confirming Anime-Sama availability. That result was superseded by the latest
  live-TV check recorded above. ADB text injection is not a substitute for
  testing actual typing on the AZERTY keyboard.

## Current implementation notes

- Unknown anime release years and synopses are nullable; the UI omits unknown
  years and no longer shows a partial episode count as a series total.
- The sample Big Buck Bunny fallback has been removed. Home and the reader
  selection screen offer a user-initiated SAF picker for local video files;
  local playback has not yet been smoke-tested on a TV.
- The Anime-Sama reader resolver was restored within the owner-reported
  authorization scope documented in `docs/PLAYBACK_PROVIDER_POLICY.md`.
  Media3/WebView presence still does not prove a real source starts successfully.
- Details no longer synthesize a `Saison 1` URL when the catalog page declares
  no season. If no real season declaration/link is available, the title is not
  marked episode-available. This means Beast Tamer may remain unavailable until
  its real season route can be obtained from catalog data without guessing.
- Library/search-history DAO writes now use a composition-owned coroutine
  scope instead of detached `CoroutineScope` instances.
- Search terms are no longer written to Android logs.
- Current architecture, provider research, identity limitations and playback
  policy are documented in `docs/`.

## Validation — December 15, 2026

- `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`: passed using the
  Android Studio JBR.
- `git diff --check`: passed.
- `adb devices -l`: no devices attached; no TV/emulator validation is claimed.
- Full outcomes and remaining risks: `docs/QA_REPORT.md`.

## Miniatures, chargements et commandes — implémentés

- Les miniatures tentent les images Kitsu, puis les stills TMDB, puis l’image catalogue Anime-Sama; chaque échec d’image passe à la source suivante. L’icône « Miniature introuvable » reste le dernier état.
- La source TMDB recherche uniquement un titre correspondant exactement (titre normalisé ou titre alternatif), puis récupère les stills de la saison confirmée. L’identifiant de série et les images de saison sont mis en cache pendant la session.
- Les images Kitsu `large` sont préférées aux originaux pour réduire le volume téléchargé.
- Le jeton TMDB est absent de la configuration de cette machine; l’appel TMDB est donc désactivé jusqu’à configuration de `tmdb.readAccessToken` dans `local.properties` ou de la variable Gradle `TMDB_READ_ACCESS_TOKEN`. Aucun jeton n’est inclus dans le dépôt.
- Le jeton client est extractible depuis un APK Android : restreindre son usage et préférer un proxy serveur avant une diffusion publique.
- Indicateurs animés ajoutés aux chargements de recherche, fiche, miniatures, saisons/épisodes, lecteur WebView et choix de lecteur. Une erreur de chargement de saison permet de réessayer.
- Le contrôle lecture/pause est plus compact et centré de façon stable; les boutons précédent/suivant absents ne décalent plus le centre. La barre d’icônes a un padding nul pour éviter les cadres/surfaces surdimensionnés.
- L’attribution TMDB officielle est visible dans les réglages. L’affiche Anime-Sama de série reste un fallback visuel, pas un still d’épisode.

## Vérification de cette itération

- `:app:testDebugUnitTest :app:assembleDebug` : réussi.
- Tests TMDB ajoutés pour la correspondance exacte de titres et le filtrage des chemins d’images non valides.
- APK installé sur la Smart TV (`192.168.137.196:5555`); `MainActivity` est restée au premier plan sans crash observé.
- Validation visuelle détaillée des nouvelles miniatures et de la commande Media3 non effectuée; les vraies images TMDB ne peuvent pas être vérifiées sans jeton configuré.

## Lecteur Media3 — UI Stitch implémentée, parcours réel à revalider

- Remplacement de la rangée de boutons générique par un lecteur cinéma plein écran : scrims haut/bas, en-tête anime/saison/épisode, timeline avec temps courant/durée et commandes de transport au centre.
- Panneau de réglages latéral animé : vitesses Media3, qualité et pistes audio réellement disponibles, sous-titres intégrés au fichier, sauts de navigation configurables (5/10/30 s) et mode Vivid.
- Les boutons épisode précédent/suivant apparaissent quand l’épisode voisin existe dans la saison chargée; ils ouvrent son parcours normal de sélection de lecteur.
- États de buffering, pause, fin de lecture et erreur/retry traités dans le même style.
- La sélection de sous-titres ne concerne que les pistes exposées par Media3; aucun bouton « skip intro » n’est affiché sans marqueurs de temps vérifiés.
- La route transmet les métadonnées de l’épisode, sans remplacer le backend ni l’URL résolue.

## Vérification de l’UI lecteur

- `:app:testDebugUnitTest :app:assembleDebug` : réussi.
- APK installé sur la Smart TV (`192.168.137.196:5555`) et application ouverte sans crash observé.
- Le smoke test a atteint le choix de lecteur pour un épisode réel, mais le provider a renvoyé « Impossible de charger les lecteurs »; aucun flux réel n’était disponible pour inspecter les contrôles Media3 ou le panneau sur la TV.
- Compatibilité phone et navigation D-pad dans le tiroir restent à valider sur appareil; pas de rendu vidéo réel revendiqué pour cette itération.

## Recherche et miniatures — implémenté et testé sur Smart TV

- Kitsu identifie d’abord les titres canoniques, alternatifs, japonais et abrégés; Kitsu ne prouve jamais la disponibilité Anime-Sama.
- Les candidats Kitsu sont affichés pendant la vérification Anime-Sama; seuls les candidats dont la fiche confirme des épisodes catalogue peuvent ouvrir une fiche de lecture.
- La saisie est temporisée de 350 ms, accepte deux caractères et annule la recherche précédente; les appels Kitsu sont annulables et les requêtes identiques sont dédupliquées.
- La comparaison de titres normalise accents, casse et ponctuation tout en conservant les écritures non latines; les URLs et slugs confirmés proviennent exclusivement des résultats Anime-Sama.
- Le cache Room conserve les recherches Kitsu avec expiration courte des absences, ainsi que les correspondances Anime-Sama vérifiées avec titre, identifiant Kitsu, slug, URL, état et date de vérification.
- Aucun plafond applicatif de résultats Kitsu ou Anime-Sama n’est appliqué; toutes les entrées renvoyées par la recherche catalogue sont vérifiées une par une et les résultats progressifs restent visibles. Le délai minimal Anime-Sama de trois secondes et la sérialisation des requêtes sont conservés.
- L’association entre Anime-Sama et Kitsu exige un titre normalisé exact, un seul candidat Kitsu et une compatibilité de type connue. Les titres ambigus restent séparés; les entrées exactes vérifiées pour une même œuvre sont regroupées sous une seule affiche et leurs saisons/films sont réunis sur la fiche.
- La recherche affiche une note en étoiles sur 10. Quand les deux sources sont disponibles, l’agrégat pondère la note Kitsu par `userCount` (popularité, pas nombre de votes) et la note TMDB par `vote_count`; ces deux mesures ne sont pas présentées comme des votes homogènes.
- L’écran de choix du lecteur indique explicitement qu’aucun lecteur en ligne n’est intégré; la confirmation catalogue ne prétend pas résoudre un flux vidéo.
- Kitsu ne peut plus fournir l’affiche d’un titre sur la base d’un seul mot commun. Les images d’affiche et d’épisode privilégient la résolution originale.
- Les affiches/miniatures absentes ou en erreur affichent une icône « introuvable » au lieu d’une illustration fictive ou d’un emplacement vide.
- La recherche d’épisodes Kitsu est conservée à la demande de la saison sélectionnée; les miniatures sont jointes par numéro d’épisode.

## Refonte Kitsu → Anime-Sama — implémentée, validation TV restante

- Tests unitaires ciblés de normalisation, alias/titres alternatifs, ambiguïté, cache et expiration, déduplication, annulation et erreurs réseau : réussis.
- `:app:testDebugUnitTest :app:assembleDebug` : réussi.
- L’APK a été construit, mais la recherche réelle sur Smart TV n’a pas encore été retestée après cette refonte.
- Sauvegarde complète avant implémentation : `C:\Users\Shadow\Documents\LiliWatch-backup-20261213-0707` (2 473 fichiers; `.git` inclus).

## Vérification de cette itération

- `:app:testDebugUnitTest :app:assembleDebug` : réussi.
- APK installé sur la Smart TV connectée via ADB (`192.168.137.196:5555`); application ouverte sans crash observé.
- Recherche `JJK` testée sur la TV : un résultat Jujutsu Kaisen avec affiche correcte.
- Captures avant/après enregistrées dans le dossier de session; la navigation fiche/épisodes et le chargement de vraies miniatures d’épisodes restent à vérifier séparément.

## Recherche et métadonnées — implémenté, validation sur TCL restante

- Ajout d’alias pour les abréviations courantes (dont `jjk` et `dbz`) avant la recherche catalogue.
- Kitsu enrichit l’affiche et les miniatures; les saisons et épisodes restent ceux réellement renvoyés par le catalogue.
- La bio complète est consultable dans une fenêtre défilante. La bio du catalogue est prioritaire; le synopsis Kitsu observé reste anglais, même avec la préférence française.
- Les saisons catalogue conservent leurs numéros d’origine; les emplacements d’épisodes vides et les scans sont ignorés sans renuméroter les épisodes valides.
- Corrigé un faux positif où un titre Kitsu secondaire sans numéro aurait pu être associé à la saison 1.

## Vérification de cette itération

- `:app:testDebugUnitTest :app:assembleDebug` : réussi.
- Les tests couvrent les alias, les saisons 2/3 et le film sans inventer la saison 1, les emplacements vides et les données image Kitsu.
- APK debug construit. Installation et validation de `jjk`, `dbz`, affiches, bio et saisons réelles sur TCL restent à effectuer.

## Completed this iteration

- Removed fictional anime from production home/search and deleted the fake repository and its tests.
- Search and detail loading now handle network, cache, and parsing failures with visible UI states.
- Added a total HTTP call timeout and preserved coroutine cancellation.
- Detail parsing now reads season declarations from the catalog's `panneauAnime(...)` data and excludes scans.
- VF/VOSTFR options use actual language links from a real season page; choosing one reloads only seasons confirmed in that version, without constructing replacement URLs.
- Unknown years, summaries, and durations are no longer fabricated for real catalog entries.
- Updated the project plan and risk register to match the current implementation.
- Media3 controls now expose supported video-track qualities rather than fixed resolution limits, plus Auto, Pause/Play, Vivid, and a timeline with current/total time.

## Verification

- `:app:testDebugUnitTest :app:assembleDebug` succeeded.
- TCL smoke test: searched `OnePiece`, opened the real One Piece record (27 catalog entries; VOSTFR first season has 61 episodes), selected VF, and opened its confirmed first VF season (Saga 2; 82 episodes).
- The app remained running throughout the search, details, language-switch, and episode-list path; no new crash was observed during this run.
- TCL HLS test with multiple available quality tracks: Pause and Vivid toggled using the remote; selecting 720p updated the displayed track status, and the position/total-duration bar was visible. The app process stayed alive with no new crash during this test.
- The Anime-Sama detail request failed before an episode could be opened, so a real episode-to-player route was not tested.
- ADB captures show a black video area during the HLS test; this may be a SurfaceView capture limitation or a rendering problem, so visible frame output is not claimed as verified.

## Search V2 implementation

- Discovery and catalog availability are now emitted as separate states in the search repository.
- Kitsu candidates are published with `VERIFYING`; provider/detail failures become `CHECK_FAILED` without erasing valid discovery results.
- Direct Anime-Sama slug lookup runs alongside discovery, remains bounded and caches confirmed/negative slug probes separately.
- Anime-Sama-only results are verified directly and are not discarded solely because Kitsu has no matching candidate.
- SearchScreen uses a vertical keyed `LazyColumn`, explicit availability labels, partial/error/loading states, search history callbacks, initial field focus and restored list/focus state.
- Room schema moved from v2 to v3 with a non-destructive `2→3` migration and a search-history entity limited to 12 distinct queries.
- Unit tests and debug APK compilation passed after integration.
- No physical-TV D-pad or screenshot validation is claimed by this automated verification.
- ADB validation reached the TV at `192.168.137.3:5555`, the debug APK installed and the app remained running.
- D-pad navigation opened the Search route and moved the focus into the field; the exact Beast Tamer text input remains limited by the TV's AZERTY keyboard automation.

## Beast Tamer episode detection investigation

- The live Beast Tamer detail and season routes return HTTP 200; the season page contains real `eps1`/`lien:` episode references.
- A prior change probed constructed Saison 1 routes when the detail page had no season declaration. That fallback has now been removed because it guessed a catalog URL and season identity.
- Added cache key versions `v3` for slug and catalog availability mappings and removed long-lived `NO_EPISODES`/`CHECK_FAILED` mapping cache entries.
- Parser tests cover episode arrays and a detail page with no declared season; the latter now confirms that no inferred season URL is requested.
- The exact Beast Tamer result after removing the guessed-route fallback has not been validated on the TV; it may correctly remain unavailable until the catalog provides a real season declaration/link.

## Remaining work

- Repeat the catalog check with several titles to cover differing page layouts and version availability.
- Smoke-test SAF local video selection and Media3 playback on an Android TV.
- Review Anime-Sama authorization and terms before connecting any online playback source.
- Implement and migrate a persistent identity-mapping model, library restoration, and episode progress.
