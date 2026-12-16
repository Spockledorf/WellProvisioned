plugins {
    kotlin("multiplatform")
}

kotlin {
    sourceSets.jsMain { resources.srcDir("../shared-web") }
    js {
        browser {
            commonWebpackConfig { outputFileName = "app.js" }
        }
        binaries.executable()
    }
}
