package com.spockledorf.wellprovisioned.domain

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Guards the rule that domain/ is pure Kotlin: no Android, Room or Hilt imports. (Java imports
 * outside platform/ would also fail the JavaScript build.)
 */
class DomainPurityTest {

    private val forbidden = listOf("android.", "androidx.", "dagger.", "javax.inject.", "com.google.")

    @Test
    fun domainHasNoAndroidRoomOrHiltImports() {
        val root = listOf(
            File("src/commonMain/kotlin/com/spockledorf/wellprovisioned/domain"),
            File("shared/src/commonMain/kotlin/com/spockledorf/wellprovisioned/domain"),
        ).first { it.isDirectory }
        val sources = root.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(sources.isNotEmpty(), "no domain sources found")

        val offenders = sources.flatMap { file ->
            file.readLines()
                .filter { line -> line.startsWith("import ") && forbidden.any { line.removePrefix("import ").startsWith(it) } }
                .map { "${file.name}: $it" }
        }
        assertTrue(offenders.isEmpty(), "domain/ must stay pure Kotlin:\n${offenders.joinToString("\n")}")
    }
}
