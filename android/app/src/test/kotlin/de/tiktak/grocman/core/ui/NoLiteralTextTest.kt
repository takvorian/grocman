package de.tiktak.grocman.core.ui

import de.tiktak.grocman.testing.BackendTexts
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * CLAUDE.md "No literal text in composables": user-facing text only through text keys. Finds string literals passed
 * where Compose shows text (`Text("…")`, `contentDescription = "…"`, `label = "…"`, `title = "…"`, `text = "…"`).
 */
class NoLiteralTextTest {

    private val literal = Regex("""(\bText\(\s*"|\b(contentDescription|label|title|text|placeholder)\s*=\s*")""")

    @Test
    fun `no literal user-facing text in Kotlin code`() {
        val findings = BackendTexts.sourceDirectory.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) -> literal.containsMatchIn(line) && !line.trimStart().startsWith("*") && !line.trimStart().startsWith("//") }
                    .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
            }
            .toList()
        assertEquals(emptyList<String>(), findings)
    }
}
