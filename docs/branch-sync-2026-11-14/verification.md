# Verification of branch 2 synchronization

## Build and tests

- Production ARM64 release build passed. Application package `com.pixel.gallery.shortcuts`;
  version `4.3.6.9-multi-entry`; base versionCode 2086 / ARM64 split 4086.
- 477 unit tests passed, with zero failures, errors or skips: app 466,
  indexed JPEG planner 5 and SSIV stored-sample selection 6. PNG has no JVM tests.
- Full x86_64 debug app and Android-test APK compilation passed.
- Both production APKs passed `zipalign -c -P 16 4`. Compiled manifests retain
  their respective launch modes and omit forced documentLaunchMode.
- Final source/index whitespace checks passed.

Release tasks were `:app:testReleaseUnitTest`, `:indexed-jpeg:testReleaseUnitTest`,
`:indexed-png:testReleaseUnitTest`, `:ssiv-pixel:testReleaseUnitTest` and
`:app:assembleRelease`. Emulator tasks were `:app:assembleDebug` and
`:app:assembleDebugAndroidTest` with `-PviewerTestVariant=testtrace`.

Local init scripts under `scratch/common-sync-20261114/` limit the checked ABI
to ARM64 or x86_64, run one worker and bound JVM resources. This does not change
the committed four-ABI/universal publishing configuration. The initial 192 MB
app-test worker hit heap limits in two large backup boundary cases; the complete
suite passed with a 768 MB test worker. Production memory settings were unchanged.

The nine native/SSIV module source trees were checked identical between the two
candidates. Branch 2 reuses these verified common library directories for its
release build; its emulator build uses branch 2's app directory from branch 1's
Gradle root. Each branch's own app, resources, generated configuration and
Android-test sources were compiled independently.

## Emulator observations

- Device: emulator-5562, x86_64. Test package `com.pixel.gallery.shortcuts.test`.
- Existing `branch-settings` instrumentation suite passed. Screenshots were
  visually reviewed.
- Ordinary launcher starts reused task 115 and the same
  MainActivity instance, rather than creating another document task.
- Desktop shortcuts -> empty list -> Create Shortcut -> Cancel passed.
- Explicit Albums and Trash shortcut intents opened separate tasks
  116 and 117, independent of
  ordinary launcher task 115. The Trash screenshot shows
  the Recycle Bin page. No launcher pin request was confirmed.
- A generated 4000 x 3000 baseline JPEG was opened from the photo grid.
  `NATIVE_FIT` resource readiness and `FIT_PREVIEW_PREDRAW` were observed.
  Four flat-color image regions matched the input within one channel value.
  Source SHA-256: `d5701848f6d766ccfd3c0968b9629e32cd4eeda5f345bd39e1dc923d3981e097`.
- The temporary JPEG and its MediaStore row were removed after checksum/name
  verification. Test apps were stopped. No production package or user media was
  installed, cleared or modified during these emulator checks.

## Artifact and evidence

- APK: `artifacts/PixelGallery-4.3.6.9-multi-entry-arm64-release.apk` (33,722,802 bytes).
- SHA-256: `ba81d59b5a5a0783f581d42ef30bd00384c96be1c0f89020281d9f6da4d92dc9`.
- Build logs, test summaries, compiled manifests/badging, settings screenshots,
  launcher/shortcut task records, preview screenshots and logs are retained in
  `scratch/common-sync-20261114/`. Init scripts and drivers are retained there too.
- Only ARM64 production and x86_64 test builds were checked. Other release ABIs,
  a universal APK, native index throughput, physical-device PiP and a 50-window
  memory run were not performed in this synchronization.

## Preservation audit

All original local paths are accounted for in `original-inventory.json` and
`decisions.json`. Additional differences from the shared source are this audit
folder and the stable-state-key adapter for `Screen.ShortcutManager`. Original archive deletions,
unchanged local blobs, native/core choices and branch identity are retained.
Backup references are `backup/main-before-common-sync-20261114` and
`backup/multi-entry-before-common-sync-20261114`. Existing archived APKs were
retained; the artifact above is the newly verified build.
