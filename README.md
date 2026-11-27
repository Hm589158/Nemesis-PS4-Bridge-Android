# Nemesis PS4 Bridge

[![Android CI](https://github.com/Hm589158/Nemesis-PS4-Bridge-Android/actions/workflows/android.yml/badge.svg)](https://github.com/Hm589158/Nemesis-PS4-Bridge-Android/actions/workflows/android.yml)
[![Latest release](https://img.shields.io/github/v/release/Hm589158/Nemesis-PS4-Bridge-Android)](https://github.com/Hm589158/Nemesis-PS4-Bridge-Android/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)

An Android app that lets you edit **Middle-earth: Shadow of War** PlayStation 4 saves with the PC-only
**Nemesis Save Editor**. It converts a save decrypted by Apollo Save Tool into the PC save format, takes the
edited file back, and rebuilds a PS4 save with a valid checksum. It can also convert a PC save directly into a
PS4 save. All processing happens on the device.

<p>
  <img src="docs/screenshots/01_home_empty.png" width="160" alt="Home">
  <img src="docs/screenshots/04_analyzer.png" width="160" alt="Save Analyzer">
  <img src="docs/screenshots/05_bridge.png" width="160" alt="Nemesis Editor Bridge">
  <img src="docs/screenshots/06_export.png" width="160" alt="Restore and Export">
  <img src="docs/screenshots/11_pc_to_ps4.png" width="160" alt="PC to PS4 conversion">
  <img src="docs/screenshots/10_analyzer_arabic.png" width="160" alt="PC to PS4 in Arabic, older game version">
</p>

> [!IMPORTANT]
> **Project status.** The conversion engine is verified against Apollo Save Tool's own checksum engine, an
> independent implementation of the PC encryption, and real PC saves. It has **not yet been verified on a real
> PS4 save or loaded on a console**. Every import is validated and anything that does not match the documented
> format is refused. Always keep a copy of your save. See [Verification](#verification).

## Features

- **Import** a decrypted save as Apollo produces it: a single `SYSTEM.DAT`, an *Export to Zip* archive, or a folder.
- **Analyze** the save before anything is converted: PS4 checksum, complete structural parse, lossless
  re-serialization, game-build comparison with the PC reference, `param.sfo` metadata and lifetime statistics.
- **Bridge to Nemesis Save Editor** by producing a PC save (`<id>_ShadowOfWar.sav`, AES-256-CBC) and a plain
  decrypted copy, then opening the editor in the browser.
- **Restore** the edited file: decrypt, validate, and diff it against the original. Container-level changes require
  explicit consent.
- **Export** a rebuilt `SYSTEM.DAT` or a complete save-folder zip. Every output is re-analyzed before it is offered,
  and every file other than the save data, `sce_sys/param.sfo` included, is carried over byte for byte.
- **Convert a PC save to PS4**: decrypt `<id>_ShadowOfWar.sav`, validate it with the same checks as a PS4 import,
  and produce a `SYSTEM.DAT` with the PS4 checksum. Optionally write it into an imported PS4 save, keeping that
  save's `param.sfo` and region and its PS4 global block (the PC global block holds PC graphics settings). The
  output is checked to contain every slot of the PC save unchanged.
- **Backups** of every input are written once, verified by SHA-256, and never overwritten.
- **Logs** of every operation and result, exportable as text.
- **Clear results**: every check list starts with a one-line verdict, warnings are separated from blocking
  problems, and saves from older game versions are explained in plain language with a safe next step.
- **Language**: Arabic when the device's primary language is Arabic, English otherwise, with right-to-left layout.

## Privacy and safety

- The app requests **no internet permission**, so it cannot upload anything. Files are accessed only through the
  system file picker.
- Original files are never modified. Outputs are always written to new files and read back to verify them.
- App data is excluded from cloud backup and device transfer.
- Nemesis Save Editor is a third-party website. Only the save data is handed to it; account data in
  `param.sfo` never is.

## Workflow

| Step | Where | What to do |
|---|---|---|
| 1 | PS4, Apollo Save Tool | Select the Shadow of War save, then *Decrypt save file* (`SYSTEM.DAT`) or *Export save game to Zip*. Copy the result to the phone. |
| 2 | **Import Save** | Choose the file, zip or folder. A backup is created first. |
| 3 | **Save Analyzer** | Every check must pass before conversion is allowed. |
| 4 | **Editor Bridge** | Create and save `00000000_ShadowOfWar.sav`, open the editor, edit, and download the result. |
| 5 | **Restore & Export** | Import the edited file, review the changes, then *Build and verify*. Save `SYSTEM.DAT` or the full zip. |
| 6 | PS4, Apollo Save Tool | Copy `SYSTEM.DAT` to `/data/apollo/<user>/<TITLE_ID>_<SAVE_DIR>/` and run *Import decrypted save file*. |

**PC → PS4.** On **Home**, choose *Convert a PC save to PS4*, then pick the PC save. Optionally import your PS4
save first so the result is written into it. Use *Convert and verify*, save `SYSTEM.DAT`, and import it with Apollo
into an existing Shadow of War save on the console, as in step 6. This direction has not yet been tested on a
console.

## How it works

| Layer | PC | PS4 (after Apollo decryption) |
|---|---|---|
| Container | `SOM3` header + AES-256-CBC; key derived from the user ID and the CRC-32 of the data | Console PFS encryption, handled by Apollo on the console |
| Integrity | CRC-32 in the `SOM3` header | 32-bit byte sum stored at offset `0x08` of the `SAVE` header |
| Game data | `SAVE` v2 container: global chunks and 3 slots of `SAVE` v31 chunk streams | Same `SAVE` header (verified); identical inner layout is the working assumption, checked on every import |

The account binding lives only in the container. The decrypted game data contains no account identifier, which
was verified on a real PC save. Full findings, sources and open questions are in
[docs/PHASE1_RESEARCH.md](docs/PHASE1_RESEARCH.md).

## Architecture

The conversion engine is plain Kotlin/JVM with no Android dependency. Each concern is a separate Gradle module
that can be tested on its own.

| Module | Responsibility |
|---|---|
| `engine/ps4-save-handler` | PS4 save container: single file, Apollo zip or folder; read-only `param.sfo` parsing |
| `engine/save-decryptor-adapter` | Classifies inputs (decrypted, still encrypted, PC-wrapped, compressed) and rejects encrypted data with instructions |
| `engine/checksum-handler` | PS4 checksum (Apollo `CUSA04402` algorithm) and CRC-32 |
| `engine/sow-parser` | Strict, lossless parser for the game's `SAVE` container, analysis and structural diff. It has no PS4 knowledge. |
| `engine/pc-save-wrapper` | PC `SOM3` / AES-256-CBC wrapper |
| `engine/nemesis-bridge` | Orchestrates the round trip and validates every step |
| `engine/save-exporter` | Rebuilds `SYSTEM.DAT` and zip outputs and verifies them |
| `engine/backup-manager` | Write-once backups with SHA-256 manifests |
| `app` | Jetpack Compose / Material 3 UI and Storage Access Framework I/O |

## Verification

| Area | Evidence |
|---|---|
| PS4 checksum | Matches Apollo's own patch engine, built from source and run on test files and on a real save ([tools/apollo-oracle](tools/apollo-oracle)) |
| PC encryption | Output is byte-identical to an independent reference implementation; re-encrypting a real PC save reproduces the original file exactly |
| Parser | Real PC saves parse to the last byte and re-serialize byte for byte; 3,000 randomly corrupted files cause no crash |
| Round trip | Without edits, the rebuilt `SYSTEM.DAT` is byte-identical to the input; with edits, only the edited chunk, derived sizes and checksum change |
| PC → PS4 | The output equals the PC data except for the checksum field (or the global block, when the PS4 one is chosen); verified on synthetic saves and a real PC save, with the checksum confirmed by Apollo |
| UI | Every screen is rendered with real engine results in tests, in light, dark and Arabic RTL |
| Not yet verified | A real PS4 `SYSTEM.DAT`, acceptance by the Nemesis web editor, and loading on a console (both directions) |

Details and a device test report template are in [docs/TESTING.md](docs/TESTING.md).

## Building

Requirements: JDK 17+ and Android SDK platform 36.

```bash
./gradlew test                 # engine tests
./gradlew :app:testDebugUnitTest :app:lintRelease
./gradlew :app:assembleRelease # app/build/outputs/apk/release/app-release.apk
```

Tests that use a real PC save run when `SOW_PC_DUMP` points to one; see [docs/TESTING.md](docs/TESTING.md).
Release builds are produced by GitHub Actions. Signing and release steps are in [docs/RELEASING.md](docs/RELEASING.md).

## Installation

Download `NemesisPS4Bridge-<version>.apk` from [Releases](https://github.com/Hm589158/Nemesis-PS4-Bridge-Android/releases/latest)
and install it (Android 8.0 or later; allow installing from this source when prompted).

## Documentation

- [Phase 1 research report](docs/PHASE1_RESEARCH.md): formats, sources, risks (Arabic)
- [Roadmap](docs/ROADMAP.md) (Arabic)
- [Testing](docs/TESTING.md) (Arabic)
- [Releasing and signing](docs/RELEASING.md) (Arabic)
- [Third-party notices](THIRD_PARTY_NOTICES.md)

## Credits

The PC encryption follows the MIT-licensed work of SystematicSkid (*shadow-of-war-save-converter*) and Marcello
Cuoghi (*shadowofwar-save-tools*). The PS4 checksum formula comes from the Apollo Save Tool patch database by
bucanero. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Disclaimer

This project is not affiliated with or endorsed by Warner Bros. Games, Monolith Productions, Sony Interactive
Entertainment, Apollo Save Tool, or the authors of Nemesis Save Editor. Use it only with your own saves and play
edited saves offline.
