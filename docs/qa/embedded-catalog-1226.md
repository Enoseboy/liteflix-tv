# TV embedded catalogue + living room iteration (2026-12-26)

Base: ab382d8 (feat/tv-real-playback). Never merged or released. Existing upstream feeds and original TV navigation/player preserved.

## Embedded APK data
* assets/embedded/catalog.json copies the user-owned project's existing 2026-12-14 phone catalogue metadata snapshot. There are no new CMS grants or live links in the bundled cold fallback. Metadata is distinct from playback.
* CatalogRepository validates the embedded snapshot and uses it when the disk cache is missing, corrupt or older. A newer valid downloaded document replaces that document only. Cold boot performs no network request until normal independent refresh. Disk clear leaves APK assets unchanged.
* assets/embedded/qa-sources.json retains four title-specific, previously strictly decoded silent NASA science visualizations from the cumulative ledger https://chatgpt.com/space/page_0d89e5b91224819189abf564b9cf3e2b. Five URLs (Earth as Art: two independent services, Moon/Sun/South Pole: one verified service each), provenance, SHA-256, duration, dimensions, no audio, no device acceptance. Data are QA, not licensed production content nor English educational tracks.
* Debug build alone can request native Media3 for exactly Earth as Art and the south-pole shade visualization through stable IDs/URL allowlist. Release bridge denies, and QA never writes ordinary playback history. Sun has individual-frame rights pending, Moon has no proven independent backup. QA files are never fetched by these tests. No user credentials, external source requests or arbitrary URL input.
* Source evidence section exposes summary only. The quality filter shows at least 1080 lines plus two independent verified services. Real playback quality policy and device acceptance remain additional gates.

## Living room features
* Original local vector artwork quality gating, details, fixed side menu, focus restoration, resume row, episode selection, native subtitle toggle, in-player channel switching already existed. Retained.
* Added separate native persisted watch-request/wish list (not a downloader, not "available"), accessible from detail and My menu. Missing metadata stays in the ID list with explicit notice. Existing favorites/history are not reused.
* New quality evidence panel is a settings tool, not a playback quality guarantee. Actual route grading, approved high resolution licensed posters, and evidence-backed intro segment metadata are not included. No guessed intro skip. Native player already has next/previous episode controls; auto-next and next-up home rail need further work.
* Official references: https://github.com/HolyArrs/HolyArrs ; https://support.plex.tv/articles/customizing-the-apps/ ; https://docs.emby.media/emby-for-android-tv.html ; https://jellyfin.org/posts/androidtv-v0.18.0/ ; https://developer.android.com/design/ui/tv/guides/foundations/navigation-on-tv . No third-party implementation copied.

## Evidence and limits
- Node existing 38/38 before edits, 40/40 after.
- Windows JDK baseline 73 tests, 12 failures on old cache rename/update semantics; modified 75 tests initially had the exact same 12 failures, two new assertions passed. Tests never reach a source URL. See latest rerun below.
- Browser scripts use the real local UI assets and mock bridge; 720p/1080p desktop Chrome, not TV. Existing focus and playback bridge regression checks pass. Evidence filter / wish list test checks actual key handlers in the browser. 
- Not installed on TV; no online playback, audio, source failure, device or family network claims. APK package app.liteflix.tv.debug only; not official signed release. Main unchanged. Device acceptance gate stays open.


## Follow-up: cached document replacement
Windows File.renameTo did not replace existing cache records. Separate desktop-only atomic move implementation preserves old data if atomic move fails; no delete-first fallback. Android/Linux rename path unchanged. W256 JDK full data suite 76/76 passed, including three embedded catalog/evidence contract tests. Chrome 1280/1920 embedded wishlist, evidence quality filter and exact-ID debug request test passed, no HTTP or JS errors.

## Next-up refinement
Home now shows next episode suggestions only for a series with an actual completed history entry and a subsequent episode ID from native metadata. In-progress titles stay in Continue Watching. No synthetic progress, no inferred episodes/auto-play, and no claim of a usable route. Actual Chrome 720p/1080p: next-up row selects the correct second episode in detail; watch queue, quality filter and explicit ID-based debug request continue passing. Node suite 41/41.
