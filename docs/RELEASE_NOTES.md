## Nemesis PS4 Bridge 1.0.0

Android app (Android 8.0+, targets Android 16) that converts a decrypted PS4 **Middle-earth: Shadow of War** save
(from Apollo Save Tool) into the PC format used by Nemesis Save Editor, and rebuilds the edited result for PS4
with the correct checksum.

**Status — please read:**
- Verified: PS4 checksum identical to Apollo's own engine; PC encryption identical to an independent reference;
  lossless round trip on a real PC save and on synthetic PS4-shaped files; 55 automated tests.
- **Not yet verified on a real PS4 `SYSTEM.DAT` or on a console.** The app checks every file it imports and refuses
  to convert anything that does not match the documented structure. Test with a copy of your save first, and
  keep the backup until the game has loaded the edited save.

Privacy: the app has **no internet permission**. Files are read and written only where you choose; the original
is backed up inside the app and never overwritten.

Signing: this build is signed with the project's public CI test key (see `docs/RELEASING.md`).

Files: `NemesisPS4Bridge-1.0.0.apk` and its `.sha256`.
