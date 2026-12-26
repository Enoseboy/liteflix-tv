# 2026-12-26 iteration 2: Native intro offer and original-size official stills

Base a03666d. Development branch only. No TV install or formal publish.

## Evidence-bound intro prompt
- Native NetworkPlayerActivity consumes a packaged app-owned list `assets/embedded/intro-cues.json` only. It verifies exact item ID, episode ID, publisher/site and line, SHA-256 of the exact media URL/cut, recorded duration, publisher-chapter provenance and explicit review. Different cuts, ambiguous duplicates, malformed/fractional timing, QA titles, live channels and unreviewed records are rejected.
- Runtime actual duration must agree within 500 ms. Only when playing inside the reviewed intro and ordinary overlays are hidden, show a discrete eight-second Select/Back offer. Neither loading nor elapsed time triggers a seek. First explicit Select seeks to confirmed end; Back dismisses without seeking; route generation, stale/expired offers and key repeat cannot seek. Uses existing seek evidence and watcher paths; never writes false completion.
- The packaged list is deliberately empty: the current title catalogue has no trustworthy episode-specific chapter records. No real title is assigned guessed markers. Synthetic chapter data exists only in JUnit test. Native player wiring compiles; actual TV prompt/seek and real chapter evidence are still pending.

## Static artwork
NASA SVS's [official usage FAQ](https://science.nasa.gov/svs/svs-faq/) states its visuals are public domain unless specifically excepted, including independently licensed music, which is excluded here. [NASA media usage](https://www.nasa.gov/nasa-brand-center/images-and-media/) disallows implying endorsement; the app shows the source and QA-only labels.
- [Earth as Art](https://science.nasa.gov/svs/cosmic-cycles-3-earth-as-art/), exact **concert artwork** JPEG [asset](https://assets.science.nasa.gov/content/dam/science/cds/svs/a010000/a014300/a014319/Cosmic_Cycles_Concert_Earth.jpg): native 3840×2160; 1,296,656 bytes; SHA-256 728ee33b52979ce53d5c4b7e4963158e2200b98b234bcbe85d5ffdbb4578fe27. The official concert cover preserves original composer/partner text as attribution, not a video/audio recording or claim of endorsement. No audio downloaded.
- [Shadows near the Moon's South Pole](https://science.nasa.gov/svs/shadows-near-the-moons-south-pole-3/), official [static illustration](https://assets.science.nasa.gov/content/dam/science/cds/svs/a000000/a004800/a004893/ShadowsMoonSouthPole_Thumbnail1.jpg): native 1920×1080, 390,905 bytes; SHA-256 03cfeadcc5270d44dd8a94a5c04f25b55c9e8125e5961de484519e81cc5ad8ee. Credit NASA SVS / Ernie Wright (USRA), LRO/LOLA and LROC WAC.
- Verified JPEG decode dimensions and visually inspected original stills. Both are explicitly mapped to exact evidence title IDs; embedded WebView asset allowlist accepts exactly two filenames, no arbitrary URL. DTO contains no remote image URL. CSS respects decoded dimensions and device pixel ratio, no artificial enlargement, clean text fallback on absent/error. The QA poster wall is in Settings/source evidence, not mislabeled in the production home or media catalogue; ordinary home vector fallback retained. No authority to attach commercial-title artwork or claim every production hero is HD.
- Existing verified silent NASA Moon source, exact publisher URL from approved ledger, now additionally available through debug-only explicit playback request. Sun still excluded because shot-level rights remain pending. No new formal production source and no video/audio requests made by this iteration.

## QA
- Desktop W256 Node 42/42; previous JDK data suite 76/76 plus 3 new native intro tests (79 total). See test suite results. 
- Offline browser tests at 1280×720, 1920×1080, 3840×2160 real local assets/mock native bridge, poster sizes and no enlargement, QA action focus, next-up/wish/quality and zero external HTTP/JS errors; prior focus regression 720/1080 passed.
- Android debug build only. No real-TV install, playback, seek, subtitle or new source admission. Main untouched.

