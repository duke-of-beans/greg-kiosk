# Greg Screen

A second wall for a tablet too old for the kiosk app (Android 5 and up). It shows one page,
`https://<Sentinel>:9443/room.html?room`, which is the wall from `greg-skylight-dashboard` copied into
Sentinel's `greg-surface-dist`. It starts with the tablet, stays awake, and dims when the page asks. Apps open on
this tablet (or their Amazon Appstore page, when it does not have them), and a round button brings the wall back.

Build on G7 with `powershell -File screen\build.ps1`, then `adb install -r screen\build\screen.apk`.
Sentinel answers it only when the tablet is in `surface/wall_devices.py` (Gregore-private) as `room`.

Fire OS 5 shows its swipe screen after a restart and lets no app remove it, so a restart needs one swipe.
The wall opens as soon as it is swiped away.
