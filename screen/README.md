# Greg Screen

A second wall for a tablet too old for the kiosk app (Android 5 and up). It shows one page,
`https://<Sentinel>:9443/room.html?room`, which is the wall from `greg-skylight-dashboard` copied into
Sentinel's `greg-surface-dist`. It starts with the tablet, stays awake, and dims when the page asks. Apps open on
this tablet (or their Amazon Appstore page, when it does not have them), and a round button brings the wall back.

Build on G7 with `powershell -File screen\build.ps1`, then `adb install -r screen\build\screen.apk`.
Sentinel answers it only when the tablet is in `surface/wall_devices.py` (Gregore-private) as `room`.

Lilly's play tablet (2027-01-01): start it once with `--es room lilly`. It then shows `/sdcard/lilly/index.html` from the tablet
itself (greg-skylight-dashboard `lilly-tablet.html`, built with the family photos and pushed over ADB), works with no Wi-Fi,
and the grown-up PIN (hold "Lilly" for 3 seconds) opens the tablet's settings for ten minutes. Its screen sleeps on battery.
Turn on the guard once: `settings put secure enabled_accessibility_services com.greg.screen/com.greg.screen.LillyGuard` and
`settings put secure accessibility_enabled 1`. It blocks the pull-down menu and puts her page back over Settings or Amazon's home.

Fire OS 5 shows its swipe screen after a restart and lets no app remove it, so a restart needs one swipe.
The wall opens as soon as it is swiped away.

## Photo frames that run Frameo (onn 10-inch, model 100096733, Android 11)

They are Android tablets underneath. On the frame: Settings, About, Beta Program on, ADB Access off and on; Wi-Fi joined; its micro-USB port to
G7, and Always allow on the frame. Then install the app, allow it to draw over others (`appops set com.greg.screen SYSTEM_ALERT_WINDOW allow`),
set it as home (`cmd package set-home-activity com.greg.screen/.ScreenActivity`), and turn Frameo and the frame's own update apps off.
The frame's address goes in `surface/wall_devices.py` as `frame`. For a room other than David's, start it once with `--es room <area>`.
