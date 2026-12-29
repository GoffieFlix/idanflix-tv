# IDANFLIX changes on top of jellyfin-androidtv v0.20.3

Kept small on purpose, so the base can be upgraded. Every touch of an upstream file is listed here and marked
`IDANFLIX` in the file where the format allows a comment. The first line of each also says between which dates it was
changed; the pictures (`mipmap-*`) were replaced on 24 December 2026.

## Ours (new files, safe in a merge)

| Path | What |
|---|---|
| `app/src/main/java/org/jellyfin/androidtv/idanflix/data` | Our service, its models, the fallback to plain Jellyfin, profiles on this TV |
| `.../idanflix/ui` | The screens: state in, callbacks out, no server code |
| `.../idanflix/app` | Fragments and the gate that connect the screens to the app |
| `.../idanflix/Module.kt` | Koin module |
| `app/src/test/kotlin/org/jellyfin/androidtv/idanflix` | Logic tests; the screens driven with remote keys and rendered to `תוצרים/2026-12-24 — first TV version` |
| `app/src/main/res/font`, `res/drawable-nodpi/app_logo.png`, `assets/licenses`, `assets/fonts` | Fonts of the mockups (OFL), logo, GPL text |
| `tools/idanflix/make_icons.py` | Makes the icon, banner and logo files |
| `tools/idanflix/cut_opening.sh`, `res/raw/idanflix_opening.mp4` | The opening video (spec 4.15), cut before its fade |

## Upstream files touched

| File | Change |
|---|---|
| `app/build.gradle.kts` | applicationId `com.goffieflix.tv` (debug and release), name IDANFLIX, version from `idanflix.version`, server address from `local.properties`, Hebrew and English resources only, zxing, test libraries |
| `gradle/libs.versions.toml` | zxing, junit4, junit-vintage, robolectric |
| `di/KoinInitializer.kt` | adds `idanflixModule` |
| `di/AppModule.kt` | client name `IDANFLIX TV` |
| `telemetry/TelemetryService.kt` | client name; no upstream repository address in reports. Reports still go to our own server only |
| `preference/UserPreferences.kt` | TV home screen rows off by default (spec 15.6) |
| `ui/navigation/Destinations.kt` | home, search and title page are ours |
| `ui/startup/StartupActivity.kt` | the session goes through `StartFragment` (first start, code sign-in, who is watching); upstream's server and user pickers are no longer shown; Hebrew; starts the opening video, which takes all keys until it ends |
| `ui/browsing/MainActivity.kt` | Hebrew; "who is watching" after four hours; the opening video goes on here; auto-off is watched over every screen |
| `ui/playback/CustomPlaybackOverlayFragment.java` | player laid out left to right; three tries and a way out when the picture does not move (spec 5.6) |
| `util/sdk/SdkPlaybackHelper.kt`, `ui/playback/PlaybackController.java` | a failed start is a message, not a crash or a black screen; Hebrew subtitles when the person chose no language on the server, English while the Hebrew is not there yet |
| `ui/playback/overlay/SkipOverlayView.kt` | the skip offer wears our button; its timing, keys and corner are upstream's |
| `ui/playback/overlay/CustomPlaybackTransportControlGlue.java` | "כיבוי אוטומטי" among the player's buttons |
| `ui/playback/PlaybackController.java` | "turn off at the end of this one": nothing else starts; the audio description is chosen for a person who wants it |
| `JellyfinApplication.kt` | the crash count behind the safe home |
| `preference/UserPreferences.kt` | "still watching?" asks by default (spec: after 3 episodes) |
| `ui/playback/stillwatching/StillWatchingFragment.kt` | our own screen for that question |
| `integration/MediaContentProvider.kt` | the TV's own search finds the films, not the collections they belong to |
| `telemetry/TelemetryService.kt` | the crash report has no logcat, build config or dump, and its stack trace has no messages |
| `ui/playback/PlaybackLauncher.kt`, `ui/playback/PlaybackControllerHelper.kt` | a subtitle choice lasts for its film or series, and only a choice is remembered |
| `AndroidManifest.xml`, `res/xml/backup_*.xml` | no backup of the TV's data (it holds the sign-ins); no microphone permission |
| `res/values/strings.xml`, `res/values-iw/strings.xml` | "Jellyfin" replaced by "IDANFLIX" in shown text |
| `LogInitializer.kt` | the store version writes no requests, and so no server address, to the TV's log |
| `ui/browsing/DestinationFragmentView.kt` | pages slide side by side over one still background |
| `ui/startup/fragment/SplashFragment.kt` | only our colour before the first screen |
| `util/PlaybackHelper.kt` | plays a chosen version of a film |
| `ui/playback/stillwatching/StillWatchingViewModel.kt` | no crash when the server goes away |
| `app/proguard-rules.pro` | names stay readable in crash reports |
| `res/xml/network_security_config.xml` | encrypted connections only |
| `res/drawable-v24/app_logo.xml`, `res/drawable/app_logo.xml` | removed: Jellyfin's logo |
| `res/mipmap-*`, `res/drawable/app_icon_*`, `res/drawable/ic_jellyfin.xml` | our icon and banner; upstream logo vectors removed or replaced |

## Build settings (`local.properties`, not committed)

```
idanflix.server=https://your-server.example      # the signed-in server
idanflix.service=                                # only if our service is not at the same address
```

A build without an address asks for one on the first start. The Google Play build has none.
The service is reached at `<address>/idanflix/api/app`, so the address should be the one behind nginx.

## Licence

The app as a whole is distributed under the GNU GPL version 3, because `media3-ffmpeg-decoder` is GPL-3.0-only. Jellyfin's
code was published under version 2 (`LICENSE`). Credit and both texts are on the About page.

## Player (spec 5, 6)

Our screens are in `idanflix/player`. Upstream files touched, each marked `IDANFLIX`:

- `CustomPlaybackOverlayFragment.java`: attaches our layer after the video manager is made; `show()` does nothing while the layer owns the screen (live TV keeps upstream's controls).
- `PlaybackController.java`: `newSeek()`, so a newer jump replaces one still loading and its late answer is dropped; the next-episode card comes also when auto-play is off.
- `VideoManager.java`: the renderers factory is `ShiftedRenderers`, for the subtitle delay.
- `MainActivity.kt`: the player's keys are asked before any view gets them.
- `nextup/NextUpFragment.kt`: shows our next-episode card.
- New file `ui/playback/IdanflixAccess.kt`: gives our code the TV player under the controller.
