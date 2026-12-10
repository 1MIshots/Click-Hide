# ClickHide release policy

- Shared features and fixes must be implemented, tested and released for both
  Android (`work/aster`) and Windows (`work/clickhide-windows`). Platform-specific
  changes require a release only for the affected platform. Do not bump or
  republish an unchanged platform just to align version numbers.
- Android and Windows have independent, strictly increasing version codes:
  Android uses `versionCode`; Windows uses `Updates.CurrentBuild`. Keep every
  platform's User-Agent, manifest, build metadata and release notes consistent.
- Preserve the existing Android APK signing certificate and Windows update-feed
  signing key. Never include private keys, user subscriptions, real device HWIDs,
  portal credentials or private server topology in public packages.
- For Android RU manifests from 0.12.14 onward, use
  `work/aster/distribution/ru-updates/sign-android-manifest.ps1` in the signing
  Windows account. Its DPAPI key lives in
  `%LOCALAPPDATA%/ClickHide/ManifestSigning/android-manifest-p256.dpapi`.
  The previous public key is for verifying the currently deployed feed during
  publication. Android trusts the new public key for incoming updates.
- Prepare a combined server bundle for shared releases, with explicit platform
  selection. Android stays on `/updates/latest.json`; Windows stays on
  `/updates/windows/latest.json`. Upload and verify payloads before committing
  each platform's manifest. Never replace one platform's feed with another's.
- Use real local protocol servers and synthetic accounts in tests. Do not fetch
  user subscription URLs or perform real payments/device deletions to test a build.
- Windows must create a current-user Start-menu shortcut. The desktop shortcut is
  optional. Internal application pages use in-window navigation, not extra windows.
- Publish new Android and Windows builds to GitHub Releases in `1MIshots/Click-Hide` as part of the existing release workflow. Use separate platform tags and attach the direct-install Android APK or the Windows installer and x64 ZIP as applicable. Point the tags at the matching source and verify the uploaded assets.
