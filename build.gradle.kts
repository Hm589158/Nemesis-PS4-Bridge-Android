plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// Every engine module is plain Kotlin/JVM: no Android dependency, testable with JUnit anywhere.
subprojects {
    if (path.startsWith(":engine:")) {
        apply(plugin = "java-library")
        apply(plugin = "org.jetbrains.kotlin.jvm")
        extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
            compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
        }
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        dependencies {
            if (path != ":engine:common") {
                add("api", project(":engine:common"))
                add("testImplementation", testFixtures(project(":engine:common")))
            }
            add("testImplementation", "junit:junit:4.13.2")
        }
        tasks.withType<Test>().configureEach {
            systemProperty("testdata.dir", rootProject.file("testdata").absolutePath)
            // Optional real-save fixtures that are not redistributable (see docs/TESTING.md).
            System.getenv("SOW_PC_DUMP")?.let { systemProperty("sow.pcDump", it) }
            testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
        }
    }
}
