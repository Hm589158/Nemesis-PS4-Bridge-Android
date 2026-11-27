# Third-party notices

## Algorithms re-implemented in this project

**PC save encryption (SOM3, AES-256-CBC key layout)** — `engine/pc-save-wrapper` re-implements the format described by:

- SystematicSkid/shadow-of-war-save-converter — MIT License, Copyright (c) 2024 SystematicSkid
- MarcelloCuoghi/shadowofwar-save-tools — MIT License, Copyright (c) 2026 Marcello Cuoghi

> Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
> documentation files (the "Software"), to deal in the Software without restriction, including without limitation
> the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
> permit persons to whom the Software is furnished to do so, subject to the following conditions:
> The above copyright notice and this permission notice shall be included in all copies or substantial portions of
> the Software.
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED.

**PS4 checksum for Shadow of War (CUSA04402)** — the formula comes from the Apollo Save Tool patch database
(`bucanero/apollo-patches`, `PS4/CUSA04402.savepatch`, "checksum by bucanero", GPL-3.0). Only the three-line
formula is re-implemented in `engine/checksum-handler`; no Apollo code is included in the app.
`tools/apollo-oracle/run_oracle.sh` downloads and builds Apollo's GPL-3.0 patcher separately, as a development-time
test oracle; it is never shipped.

**SAVE container layout** — determined by inspecting `data/save_dump.sav` from SystematicSkid/shadow-of-war-save-editor
(no license; the file is not redistributed here) and the save-format note in rehan-remade/universal-modder.

## Libraries

AndroidX, Jetpack Compose, Material 3, Kotlin and kotlinx.coroutines — Apache License 2.0.
Test-only: JUnit (EPL 1.0), Robolectric (MIT), Roborazzi (Apache 2.0).

Middle-earth: Shadow of War is a trademark of Warner Bros. Entertainment Inc. This project is not affiliated with or
endorsed by Warner Bros., Monolith Productions, Sony Interactive Entertainment, the Apollo Save Tool project or
the authors of Nemesis Save Editor.
