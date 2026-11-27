## Nemesis PS4 Bridge 1.3.0

Android app (Android 8.0+, targets Android 16) for editing **Middle-earth: Shadow of War** PS4 saves with
Nemesis Save Editor, and for converting PC saves to PS4.

### What's new in 1.3.0
- **Clear verdict on every check list**: "all checks passed", "ready, with warnings (warnings do not block the
  conversion)", or "cannot continue". Passed checks are folded so that warnings and problems stand out.
- **Saves from older game versions are recognized.** Instead of several separate technical warnings, the app
  explains in the app language that the save comes from an earlier game version, that it can still be converted,
  and how to get the safest result: load it once in the latest game version and save again.
- **New Home screen**: the two tasks, *Edit a PS4 save* and *Convert a PC save to PS4*, are now the first thing
  on Home.

### Status
- Verified: PS4 checksum identical to Apollo's own engine; PC encryption identical to an independent reference;
  lossless round trips; PC → PS4 output verified on real PC saves, including one from an older game version.
- **Not yet verified on a real PS4 save or on a console, in either direction.** Back up your PS4 save and test
  with a copy first.

Privacy: the app has **no internet permission**. Signed with the project's public CI test key (see
`docs/RELEASING.md`); installs as an update over earlier versions.
