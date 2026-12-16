plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    sourceSets.jsMain { resources.srcDir("../shared-web") }
    // The JS target, not Wasm: Compose's Wasm build needs Safari 18.2 (WasmGC); the user's iPhone runs iOS 16.
    js {
        browser {
            commonWebpackConfig { outputFileName = "app.js" }
        }
        binaries.executable()
    }
    sourceSets {
        jsMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
        }
    }
}
