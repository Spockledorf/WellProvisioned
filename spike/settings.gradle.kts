// M11 spike: two throwaway test pages for the iPhone (plain HTML vs Compose for web).
// A separate build, so the Android app and its CI are untouched. Build with: ../gradlew -p spike site
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        google()
    }
    plugins {
        kotlin("multiplatform") version "2.4.21"
        kotlin("plugin.compose") version "2.4.21"
        id("org.jetbrains.compose") version "1.13.0"
    }
}
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}
rootProject.name = "wellprovisioned-spike"
include(":html", ":compose")
