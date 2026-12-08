## v2.9.28 — Live tuning and startup measurement
Fast live mode caps minimum/maximum buffer at 10/30 seconds while retaining 500 ms startup and 1500 ms rebuffer thresholds. Movie and series buffering unchanged. Live queue construction snapshots hidden-item/group preferences once instead of repeatedly reading them. Settings displays saved catalog restore time; existing first-frame tuning metric retained. No database migration or network stack changes. Build and device benchmarks pending.

## v2.9.27 - Movie compatibility

Session-only movie recovery menu: prefer AVC/AAC and 1080p, video-only, audio-only, or restart. Preferences do not transcode streams or guarantee alternate tracks. Permanent format, decoder, audio and selected HTTP errors stop automatic retries. Build and device tests pending.

## v2.9.21 — Jump Back In controls and movie compatibility
Based on uploaded repository v2.9.19, not verified equivalent to installed v2.9.20.1. Adds confirmed selective clearing, long-press shelf item controls, movie-only decoder fallback and bounded buffer allocation, non-retry handling of movie parser/decoder errors, and redacted last error code. No database schema or signing changes. Build and device playback not verified locally. Version code 40 must exceed installed version code for upgrade.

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

## 2.9.22
Adds bounded local movie diagnostics (selected MIME types, dimensions, audio channels, error codes, elapsed time and available RAM), copy/clear report, configurable recent history limit and duplicate retry guard. No URLs or credentials included in diagnostic events. Existing decoder fallback retained. No Android compilation or device testing performed. Native process crashes may not produce player callbacks. Baseline is 2.9.21 source derived from 2.9.19.

## v2.9.23
Movie and series details with provider metadata, explicit play/resume/restart, season picker, episode watched controls and movie viewing filters. Metadata is optional and fetched asynchronously for Xtream titles; M3U uses existing catalog information. No external metadata service. Existing signing workflow and database schema unchanged. Source review only; Android compilation and device tests pending.

## v2.9.24
Memory-weighted artwork cache (2–16 MiB), smaller live logos, bounded image decoding and request queue, weak view references and stale binding checks, poster row recycling, memory-pressure cache eviction. No playback or database changes. Android build and device testing pending.

## v2.9.25 — Lifecycle and resource management
- Cancel pending reconnect state consistently when callbacks are removed.
- Scope maintenance and monitoring timers to visible activity, retaining VPN and progress monitoring in picture-in-picture.
- Save playback progress every 15 seconds while playing, and before destruction.
- Clear queued artwork on ordinary backgrounding; shut down activity-owned VPN executor on destruction without interrupting active VPN operations.
- Preserve catalog and signing configuration. Android build and device testing pending.

## v2.9.26 — TV remote navigation
TV-only high contrast focus outlines, list/grid selection highlight, focus scrolling for cards, and in-session restoration of last opened catalog item per provider and section (bounded to 32 sections). Corrected stale diagnostics version. No playback or database changes. Android build and physical remote testing pending.


## v2.9.29 — Device compatibility
Automatic, Standard and Resource saver profiles in Settings. Automatic uses Android low-RAM detection or TV app heap <=192 MiB. Saver uses 256px poster decode target and 16 MiB movie buffer target (standard: 384px and 32 MiB). Decoder fallback now also enabled for series. Device type, app heap and effective profile shown in Settings and diagnostics. Changes apply to new playback and artwork requests. No database or signing changes. Build and physical device testing pending.
