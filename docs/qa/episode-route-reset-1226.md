# Replacing episode route choices (2026-12-26)
Base ecbaecc, development branch only. Real app HTML/JS loaded into headless desktop Chrome on W256 with a synthetic native bridge and HTTP(S) denied.

**Reproduced:** Select episode 1 with the remote Confirm key. A mocked successful resolution supplies two routes. Select episode 2. Before patch, both episode 1 route buttons remain present, focusable, and bound to episode 1's token. The previous-episode test failed at 1280x720. This can present outdated choices while episode 2 is pending or has failed. It does not establish a native player playback failure.

**Fix:** hide the route group and remove its old controls at the start of every resolution. Keep the requested episode focused and honor the existing request ID/item/episode guards. Only a current success repopulates the buttons.

**Verified:** `python scripts/check_episode_route_reset.py` covers pending then empty, cancelled, error, immediate native refusal, 15-second timeout with late success, and a successful replacement. In every case the previous reply is injected and ignored. On valid success, pressing Confirm on route B sends episode 2's token/index 1. 6 scenarios at each of 720p/1080p/4K, zero HTTP or JS errors. `python scripts/check_embedded_catalog_ui.py` also passed at all three sizes; 42/42 Node tests passed. Application change is exclusively in packaged JS. No real media fetch, new APK, device run, or main/release modification. R2 APK does not contain this correction.
