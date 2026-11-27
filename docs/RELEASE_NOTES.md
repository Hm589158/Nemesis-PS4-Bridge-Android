## Nemesis PS4 Bridge 1.2.0

Android app (Android 8.0+, targets Android 16) for editing **Middle-earth: Shadow of War** PS4 saves with
Nemesis Save Editor, and for converting PC saves to PS4.

### What's new in 1.2.0
- **PC → PS4 conversion** (Home → *Convert a PC save to PS4*): decrypts a PC save (`<id>_ShadowOfWar.sav`, or a
  decrypted copy), validates it with the same checks as a PS4 import, and produces a `SYSTEM.DAT` with the PS4
  checksum for Apollo's *Import decrypted save file*.
- Optional PS4 target: write the result into an imported PS4 save, keeping its `param.sfo`, icons and region,
  and (by default) its PS4 global block instead of the PC one, which holds PC graphics settings.
- The output is proven to contain every slot of the PC save unchanged before it is offered.

### Status
- Verified: PS4 checksum identical to Apollo's own engine (also on the PC → PS4 output of a real PC save);
  PC encryption identical to an independent reference; lossless round trips; 67 automated tests.
- **Not yet verified on a real PS4 save or on a console, in either direction.** Back up your PS4 save and test
  with a copy first.

Privacy: the app has **no internet permission**. Signed with the project's public CI test key (see
`docs/RELEASING.md`); installs as an update over earlier versions.
