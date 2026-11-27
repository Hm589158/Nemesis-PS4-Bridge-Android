## Nemesis PS4 Bridge 1.1.0

Android app (Android 8.0+, targets Android 16) that converts a decrypted PS4 **Middle-earth: Shadow of War** save
(from Apollo Save Tool) into the PC format used by Nemesis Save Editor, and rebuilds the edited result for PS4
with the correct checksum.

### What's new in 1.1.0
- **The app follows the device language.** Arabic when the device's primary language is Arabic; English for every
  other language (including devices where Arabic is only a secondary language). Layout switches to right-to-left
  in Arabic.
- Messages, verification titles, statistics, labels and error explanations are now fully localized. Technical
  details (offsets, checksums, file names) are shown as reported by the engine.
- Releases now ship the APK only.

### Status
- Verified: PS4 checksum identical to Apollo's own engine; PC encryption identical to an independent reference;
  lossless round trip on a real PC save and on synthetic PS4-shaped files (60 automated tests), plus a manual
  check on a second real PC save.
- **Not yet verified on a real PS4 save or on a console.** The app checks every file it imports and refuses to
  convert anything that does not match the documented structure. Test with a copy of your save first.

Privacy: the app has **no internet permission**. Files are read and written only where you choose; the original
is backed up inside the app and never overwritten.

Signing: signed with the project's public CI test key (see `docs/RELEASING.md`). Installs as an update over 1.0.0.
