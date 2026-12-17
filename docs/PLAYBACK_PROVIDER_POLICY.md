# Playback provider policy

Reviewed: 2026-12-17.

## Separate availability facts

These are different facts and must not be collapsed into one `available`
boolean:

1. Anime metadata exists.
2. A catalog entry exists.
3. An episode listing exists.
4. An authorized playback source exists.
5. That source is currently reachable.

The current app can establish some catalog/episode facts from its configured
catalog connector. That does not establish permission to play any video.

## Current app behavior

- The sample Big Buck Bunny MP4 fallback has been removed. No sample stream is
  shown under a real anime title.
- Home and the player-selection UI state that no authorized online playback
  provider is configured. Both offer a user-initiated Storage Access Framework
  picker for local video files and send the selected URI directly to Media3.
- `AnimeSamaPlaybackProvider` is integrated for the narrow Anime-Sama reader
  flow restored from the project backup. It lists only reader references
  present in the selected season page, resolves the selected reference through
  the backup's `api/lien.php` path, and accepts only returned HTTP(S) reader
  URLs or `.mp4`/`.m3u8` media URLs.
- The project owner reports that authorization covers direct resolution from
  the reader hosts returned by this Anime-Sama flow. This is a user-provided
  authorization statement, not an independent verification or a blanket
  approval for other hosters, including Streambert's sources.
- Direct media URLs are passed to Media3. If the returned reader page does not
  expose a recognized direct media URL, its actual returned page may be opened
  in WebView; no substitute URL is created.
- The provider does not bypass DRM, authentication, paywalls, CAPTCHA,
  geographic restrictions or other access controls. It does not record or
  download streams.
- Media3 and WebView remain separate playback paths; their presence alone is
  not proof that a source is reachable or playback works end to end.
- Local playback uses the picker-granted read access for the current playback
  session; the app does not scan folders or persist the URI permission.

## Allowed future providers

For Anime-Sama, stay within the owner-reported authorization and exact reader
resolution flow above; do not extend it to additional providers or hosters.
For any new provider, use documented/licensed integrations with appropriate
authorization, official embeds where terms allow in-app use, public-domain or
openly licensed media, and user-selected local files. Record provider
attribution and terms. Never bypass DRM, authentication, paywalls, CAPTCHA,
geographic restrictions or other access controls.

For local files, use a user-initiated Storage Access Framework picker and
Media3. Do not scan unrelated folders, upload media or persist access beyond
what the user granted.

## Error behavior

An empty source list is not a successful playback result. Report unavailable,
unauthorized, unsupported, network and parse outcomes separately. Do not
invent a fallback URL, expose resolved URLs in logs, or claim playback is
working until a permitted source has been exercised end to end.
