package de.tiktak.grocman.core.ui

import de.tiktak.grocman.testing.BackendTexts
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * CLAUDE.md "No literal text in composables": user-facing text only through text keys. Finds string literals where
 * Compose or Android shows text, also across line breaks (H7): `Text("…")`, `Text(\n"…")`, `contentDescription = "…"`,
 * `label`/`title`/`text`/`placeholder`/`supportingText = "…"`, `UiMessage.server("…")` (server texts only come from
 * answers), `buildAnnotatedString`, `AnnotatedString("…")`, `Toast`, and string constants with two words (texts hidden
 * in a constant; tags, keys and protocol prefixes such as `"Bearer "` have none). Comment lines are ignored.
 *
 * Still open: a literal assembled elsewhere and passed through a variable or function without a blank, which only a
 * syntax-tree based check (Lint rule) would see.
 */
class NoLiteralTextTest {

    private val patterns = listOf(
        Regex("""\bText\(\s*""""),
        Regex("""\b(contentDescription|label|title|text|placeholder|supportingText)\s*=\s*""""),
        Regex("""UiMessage\.server\(\s*""""),
        Regex("""\bbuildAnnotatedString\b"""),
        Regex("""\bAnnotatedString\(\s*""""),
        Regex("""\bToast\b"""),
        Regex("""\bconst val \w+\s*=\s*"[^"]*\p{L}\s+\p{L}[^"]*""""),
    )

    @Test
    fun `H7 no literal user-facing text in Kotlin code`() {
        val findings = BackendTexts.sourceDirectory.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file -> findings(file.name, file.readText()) }
            .toList()
        assertEquals(emptyList<String>(), findings)
    }

    @Test
    fun `H7 the check sees the known bypasses`() {
        val bypasses = listOf(
            "Text(\n    \"Hello\")",
            "UiMessage.server(\"Hello\")",
            "buildAnnotatedString { append(x) }",
            "Toast.makeText(context, x, 0)",
            "const val GREETING = \"Hello there\"",
            "Icon(icon, contentDescription = \"Back\")",
        )
        bypasses.forEach { assertEquals(it, 1, findings("Probe.kt", it).size) }
        assertEquals(emptyList<String>(), findings("Probe.kt", "const val BEARER = \"Bearer \"\nconst val TAG = \"settings.unlock\"\n// Text(\"comment\")\nText(text(key))"))
    }

    private fun findings(name: String, source: String): List<String> {
        val code = source.lines().filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("//") }.joinToString("\n")
        return patterns.flatMap { pattern -> pattern.findAll(code).map { "$name: ${it.value.trim()}" } }
    }
}
