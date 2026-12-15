package com.spockledorf.wellprovisioned.domain

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the rule that domain/ is pure Kotlin: no Android, Room or Hilt imports. */
class DomainPurityTest {

    private val forbidden = listOf("android.", "androidx.", "dagger.", "javax.inject.", "com.google.")

    @Test
    fun domainHasNoAndroidRoomOrHiltImports() {
        val root = listOf(
            File("src/main/java/com/spockledorf/wellprovisioned/domain"),
            File("app/src/main/java/com/spockledorf/wellprovisioned/domain"),
        ).first { it.isDirectory }
        val sources = root.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("no domain sources found", sources.isNotEmpty())

        val offenders = sources.flatMap { file ->
            file.readLines()
                .filter { line -> line.startsWith("import ") && forbidden.any { line.removePrefix("import ").startsWith(it) } }
                .map { "${file.name}: $it" }
        }
        assertTrue("domain/ must stay pure Kotlin:\n${offenders.joinToString("\n")}", offenders.isEmpty())
    }
}
