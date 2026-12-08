# TRIGGS TV 3.0.0 — Created by: TriggsTech

Integrated release candidate, based on v2.9.29. No channels or subscriptions included. Use authorized sources only.

## Changes in 3.0.0
- Release center under Settings with device summary, provider management, guide, diagnostics, backup, recordings and downloads shortcuts.
- Settings section labels and narrow-screen home action layout refinement.
- Guide-only maintenance now uses the current catalog for channel mapping; empty guide refreshes retain existing data.
- Version code 49, version name 3.0.0; diagnostic version updated.
- Existing package ID, catalog schema, preferences, Media3 version, provider user-agent defaults and permanent signing workflow unchanged.

## Build and upgrade
Upload app/ and README.md to the existing repository, preserving paths. Existing workflow Build TREAM APK uses Gradle 8.9, JDK 17 and Android SDK 35, and requires the existing permanent signing secrets. Download TREAM-APK from a successful Actions run. Install over the previous version using the same signing key. Back up settings first; do not uninstall to work around a signing mismatch. The encrypted portable backup is not a backup of downloaded media or recordings.

## Validation before distribution
- Compile and verify signed APK; confirm version 3.0.0 and code 49.
- Upgrade from 2.9.29 without uninstalling; check saved catalog, providers, favorites, history, resume and VPN settings.
- Test phone, tablet, Fire TV and Android/Google TV, including D-pad navigation and narrow portrait home.
- Test Live TV, movies, series, compatibility modes, PiP, reconnect and tuning measurements.
- Test EPG automatic/manual refresh, guide-only scheduled refresh and retention on empty response.
- Test recording start/stop/playback, downloads/offline, encrypted backup and restore on a spare device.
- Check About screen and diagnostic report version.

Source-level checks only. APK compilation and physical device testing pending. Provider support, codec availability, recording/download reliability and native decoder crash resolution are not guaranteed. Existing HTTP support is retained for legacy providers; prefer HTTPS.
