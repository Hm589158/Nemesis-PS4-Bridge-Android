// Rebuilds PS4 output (SYSTEM.DAT, Apollo zip) and re-verifies it before anything is written.
dependencies {
    api(project(":engine:ps4-save-handler"))
    implementation(project(":engine:checksum-handler"))
}
