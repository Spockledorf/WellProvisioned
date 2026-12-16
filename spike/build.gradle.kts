plugins {
    kotlin("multiplatform") apply false
    kotlin("plugin.compose") apply false
    id("org.jetbrains.compose") apply false
}

// Puts both production builds and the landing page together in build/site, the folder Pages serves.
tasks.register<Sync>("site") {
    dependsOn(":html:jsBrowserDistribution", ":compose:jsBrowserDistribution")
    into(layout.buildDirectory.dir("site"))
    exclude("**/*.map")
    from("site")
    from(project(":html").layout.buildDirectory.dir("dist/js/productionExecutable")) { into("html") }
    from(project(":compose").layout.buildDirectory.dir("dist/js/productionExecutable")) { into("compose") }
}
