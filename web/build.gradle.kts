// The iPhone web app (docs/PLAN.md, M11): plain HTML from Kotlin/JS, the shared domain/ for its
// rules, IndexedDB for its data, the M10 gist for sync. Served by GitHub Pages (pages.yml).
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    js {
        browser {
            commonWebpackConfig { outputFileName = "app.js" }
            // The tests run in Node.js (below); a browser test run would need a headless browser.
            testTask { enabled = false }
        }
        nodejs()
        binaries.executable()
    }
    sourceSets {
        jsMain.dependencies {
            implementation(project(":shared"))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        jsTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// What GitHub Pages serves: the production build, without source maps.
tasks.register<Sync>("site") {
    dependsOn("jsBrowserDistribution")
    from(layout.buildDirectory.dir("dist/js/productionExecutable"))
    exclude("**/*.map")
    into(layout.buildDirectory.dir("site"))
}
