// Orchestrates PS4 -> PC (editor) -> PS4 and all cross-checks.
dependencies {
    api(project(":engine:common"))
    api(project(":engine:ps4-save-handler"))
    api(project(":engine:save-decryptor-adapter"))
    api(project(":engine:checksum-handler"))
    api(project(":engine:sow-parser"))
    api(project(":engine:pc-save-wrapper"))
    api(project(":engine:save-exporter"))
    api(project(":engine:backup-manager"))
}
