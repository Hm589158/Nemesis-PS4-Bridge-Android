pluginManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://repo1.maven.org/maven2")
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://repo1.maven.org/maven2")
    }
}

rootProject.name = "NemesisPS4Bridge"

//APP include(":app")
include(
    ":engine:common",
    ":engine:checksum-handler",
    ":engine:ps4-save-handler",
    ":engine:save-decryptor-adapter",
    ":engine:sow-parser",
    ":engine:pc-save-wrapper",
    ":engine:nemesis-bridge",
    ":engine:save-exporter",
    ":engine:backup-manager",
)
