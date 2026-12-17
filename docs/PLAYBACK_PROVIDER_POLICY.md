# Playback provider policy

Reviewed: 2026-12-15.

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
- The undocumented Anime-Sama reader/stream resolver has been removed. No
  catalog-site playback extraction is implemented.
- Media3 and WebView UI components remain in the project. Their presence does
  not mean a playback provider is integrated or validated.
- Local playback uses the picker-granted read access for the current playback
  session; the app does not scan folders or persist the URI permission.

## Allowed future providers

Consider only documented/licensed integrations with appropriate developer
authorization, official embeds where terms allow in-app use, public-domain or
openly licensed media, and user-selected local files. Record provider
attribution and terms. Resolve playback only through the provider's documented
method; never bypass DRM, authentication, paywalls, CAPTCHA, geographic
restrictions or other access controls.

For local files, use a user-initiated Storage Access Framework picker and
Media3. Do not scan unrelated folders, upload media or persist access beyond
what the user granted.

## Error behavior

An empty source list is not a successful playback result. Report unavailable,
unauthorized, unsupported, network and parse outcomes separately. Do not
invent a fallback URL, expose resolved URLs in logs, or claim playback is
working until a permitted source has been exercised end to end.
