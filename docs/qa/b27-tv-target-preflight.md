# B27: Selecting a TV without interrupting phone testing

To see the registered-device counts, use `python scripts/check_b27_tv_target.py`. This calls only `adb devices`; even if exactly one device is online, it never chooses it. It prints no serial/hostnames.

When the owner has identified the physical television and it is already paired/authorized, add `--serial <known-TV-serial>`. The script addresses only this registered transport, uses read-only Android TV flags, excludes common emulator identities and reports eligibility for the **manual check**, never physical acceptance. Device flags alone cannot prove a device is physical. It never contacts a subnet, pairs, connects, installs or starts an app. Exit 0: inventory retrieved (no target) or designated candidate; 1: selected target not eligible; 2: failed to read ADB data. Also see the [hardware gate](tv-next-ten-hardware-gates.md) for the independent same-signer APK check and the full remote-control test.

## 2026-12-19, W256

- Default CLI: 1 registered, 1 online, no TV selected. No device-side commands; no claim about device identity from this inventory.
- Fixed five **working-copy only** stale CRLF files in an already-existing checkout after checking every normalized byte against HEAD; otherwise the homepage hash gate correctly refuses this checkout. No content change. Raw bytes of all five now match HEAD. Fresh checkouts already use LF.
- 42 Python + 38 Node tests green. For offline test fixtures the script distinguished absent/offline/unauthorized targets, leanback-only non-TV, designated TV, emulator and malformed inventories. Synthetic TV flags do not prove actual hardware.
- Re-ran Chromium at 1280x720 and 1920x1080: after a rejected play, remote Enter retried the same film without moving focus; an accepted retry cleared the old error. Zero external requests. These are desktop checks, not proof of playback.
- No APK, key, installation, next TV iteration or physical-TV acceptance.
