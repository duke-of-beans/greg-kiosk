# greg-kiosk

12KB fullscreen WebView kiosk APK for Wall Greg's two-panel display system.

## What It Does

Custom Android APK that replaces the home launcher on Wall Greg devices (Fire HD 8 and Skylight tablet). Boots straight to a fullscreen WebView with:

- Immersive sticky mode (no system chrome)
- `BOOT_COMPLETED` receiver + `HOME` category (survives reboot)
- JavaScript, DOM Storage, media autoplay enabled
- Cleartext traffic for localhost fallback
- Auto-reload on network error

## Devices

| Device | Serial | Content |
|--------|--------|---------|
| Skylight (dashboard) | 3481E0000131 | `greg-skylight-dashboard` on Vercel |
| Fire HD 8 (face) | GCC19D04134608TV | `greg-surface-web` on Vercel |

## Build

Requires Android SDK build-tools 35 and JDK 21. Build on G7:

```
D:\Tools\greg-kiosk\build.bat
```

Produces `build/greg-kiosk.apk` (debug-signed, ~12KB).

## Prototype: ACT-R chore glow

`src/prototypes/chore-actr.js` is a UI-free module that scores chore completion
histories with ACT-R base-level activation and returns a 0-1 glow plus a
"needs attention" flag. Try it with `npm test` or
`node src/prototypes/chore-actr-demo.js`. No kiosk visuals are wired to it yet.
See `docs/prototypes/README-wo-20261212-652fb052.md`.

## Architecture

- Target SDK 28 (bypasses Android 11 scoped storage restrictions)
- `KioskActivity` loads URL from intent data, or falls back to `/sdcard/dashboard.html`
- `/sdcard/dashboard.html` contains a meta-refresh redirect to the Vercel URL
- busybox httpd started as fallback for localhost content serving

## Power

On 2026-12-27 the NUC lost power twice with no shutdown in its log, while it also powered two tablets over USB and ran on an undersized brick. Charge the tablets from the wall. `nuc/small-brick.service` (in `/etc/systemd/system/`) keeps the processor from boosting until the 90 W brick is in; then `sudo systemctl disable --now small-brick`.
