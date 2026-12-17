# Anime identity and mapping

Reviewed: 2026-12-15.

## Current implementation

The app does not yet have a unified identity-mapping engine. `Anime.id` is
currently a string based on a catalog slug (`as:<slug>`) when a catalog entry
is linked, or a Kitsu ID (`kitsu:<id>`) for metadata-only candidates. A search
candidate also carries a match score, catalog entry and catalog availability,
but not a persisted mapping record with provenance, verification state or
explainable evidence.

Kitsu metadata matching and catalog availability are separate operations, but
the current title-based association can still be ambiguous. A similarity score
must not be treated as authoritative identity proof. The app does not
currently query AniList, TMDB IDs, MAL IDs or a cross-reference dataset for
identity resolution.

## Required identity contract

Any future identity layer must:

- Give each canonical work a stable internal LiliWatch ID.
- Store provider IDs as typed references, unique by provider plus external ID.
- Preserve mapping method, evidence, confidence, checked time and status.
- Distinguish `VERIFIED`, `HIGH_CONFIDENCE`, `CANDIDATE`, `AMBIGUOUS`,
  `REJECTED` and `NOT_FOUND`.
- Merge automatically only on an authoritative shared ID or strong,
  compatible evidence; fuzzy title similarity alone remains a candidate.
- Keep remakes, sequels, films, OVAs, specials and cours distinct unless
  provider relations and compatible metadata establish the relationship.
- Keep Anime-Sama catalog-entry identity distinct from metadata-provider
  identity and video playback rights.
- Persist mappings with a non-destructive Room migration and test the
  migration from each supported prior schema.

## Safe implementation sequence

1. Define provider/reference/status/evidence types and deterministic unit tests.
2. Benchmark current matching against a fixed corpus, including ambiguous
   titles and remakes.
3. Add a Room mapping table with a unique `(provider, externalId)` constraint,
   provenance and revalidation metadata; preserve existing favorites/history.
4. Integrate authoritative cross-references only after their source terms and
   maintenance are checked.
5. Add a diagnostics view that explains match evidence without exposing search
   history, credentials or resolved media URLs.

No phase above should be reported as complete until code, migrations and tests
are implemented and verified.
