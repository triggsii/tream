# TREAM — Created by: TriggsTech
Initial native Android MVP. No channels included. Use authorized sources only.

## Build an installable APK without Android Studio
1. Create a private GitHub repository and upload the contents of this folder, including the hidden `.github/workflows/build.yml` file (use Git or GitHub Desktop if browser upload omits hidden folders).
2. Open Actions → Build TREAM APK → Run workflow (or wait for the push build).
3. Open the successful run and download TREAM-APK under Artifacts. Unzip and install app-debug.apk on Android, permitting installation from your chosen file manager. Fire TV can use ADB sideloading.
4. Debug signing is for testing only. GitHub runners may generate different signing keys on subsequent builds; uninstalling the old build may be necessary and erases local preferences. Configure persistent release signing before distribution.

Local alternative: JDK 17, Android SDK 35, Gradle 8.9; run `gradle assembleDebug`.

Implemented source: M3U URL/file import, direct HLS URL manifests, Xtream live categories and streams, search, category filtering, hashed favorite identifiers, font scaling, video aspect modes, Media3 playback, phone/TV launcher declarations. Playlist and credentials are session-only; favorites require reloading the same playlist. HTTP is enabled for legacy providers; use HTTPS whenever possible. No telemetry or included providers.

Not yet implemented: persistent provider profiles, VOD/series, EPG, history, parental controls, PiP, custom decoder/resolution selection, release signing, polished TV focus/layout and error recovery. No build or device test has been performed in this environment. Validate on phone and TV before relying on it. Target SDK 35 edge-to-edge behavior also needs device testing.

### v2.9.19
- Encrypted catalog chunks, format-1 compatibility, WAL and bounded row size.
- Separate catalog restoration from screen navigation; serialize catalog writes across Activity recreation.
- Preserve permanent signing workflow. Device and build verification pending.
