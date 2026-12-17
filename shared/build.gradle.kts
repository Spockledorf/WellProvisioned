// The app's rules (domain/), shared by the Android app (JVM) and the iPhone web app (JavaScript).
// Pure Kotlin: no Android, Room or Hilt. See docs/PLAN.md, M11.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

// Test data files as Kotlin strings, so tests on JavaScript (which cannot read files) use the same
// files as tests on the JVM: the seed units and a saved recipe page.
val fixtureFiles = mapOf(
    "REFERENCE_DATA_JSON" to rootProject.file("seed/reference_data.json"),
    "RECIPE_PAGE_HTML" to file("src/testFixtures/resources/import/recipe_page.html"),
)
val seedFixture = tasks.register("generateSeedFixture") {
    val output = layout.buildDirectory.dir("generated/seedFixture/kotlin")
    inputs.files(fixtureFiles.values)
    outputs.dir(output)
    doLast {
        val constants = fixtureFiles.entries.joinToString("\n") { (name, input) ->
            val text = input.readText().replace("\r\n", "\n")
                .replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
                .lines().joinToString("\\n\" +\n    \"")
            "internal const val $name: String =\n    \"$text\"\n"
        }
        val file = output.get().file("com/spockledorf/wellprovisioned/domain/Fixtures.kt").asFile
        file.parentFile.mkdirs()
        file.parentFile.listFiles()?.forEach { it.delete() }
        file.writeText(
            "// Generated from the test data files by :shared:generateSeedFixture. Do not edit.\n" +
                "package com.spockledorf.wellprovisioned.domain\n\n" + constants,
        )
    }
}

kotlin {
    explicitApi()
    // expect/actual classes (LocalDate, DayOfWeek) are Beta but stable in practice; silence the notice.
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }
    jvmToolchain(21)

    jvm()
    js {
        // Domain tests run in Node, the same JavaScript engine family the web app runs in.
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest {
            kotlin.srcDir("src/testFixtures/kotlin")
            kotlin.srcDir(seedFixture)
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}
