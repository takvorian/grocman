package de.tiktak.grocman.buildlogic.texts

import kotlin.test.Test
import kotlin.test.assertTrue

/** Q-I18N-4 / Q-I18N-8: the generated resources and key constants. */
class TextSourceWriterTest {

    private val writer = TextSourceWriter("de.example.generated", "de.example", "de.example.app")

    @Test
    fun `Q-I18N-4 strings are unformatted and escaped`() {
        val xml = writer.stringsXml(mapOf("android.b.c" to "50 % @x", "android.a.b" to "one"))
        assertTrue(xml.contains("<string name=\"android_a_b\" formatted=\"false\">\"one\"</string>"), xml)
        assertTrue(xml.contains("<string name=\"android_b_c\" formatted=\"false\">\"50 % \\@x\"</string>"), xml)
        assertTrue(xml.indexOf("android_a_b") < xml.indexOf("android_b_c"), "sorted")
    }

    @Test
    fun `fixture strings are not translatable`() {
        assertTrue(writer.stringsXml(mapOf("android.a.b" to "x"), translatable = false).contains("translatable=\"false\""))
    }

    @Test
    fun `Q-I18N-8 every key becomes a constant and an entry of byConstantName`() {
        val source = writer.textKeys(setOf("android.login.title", "common.enum.Permission.STOCK_READ"))
        assertTrue(source.contains("package de.example.generated"))
        assertTrue(source.contains("import de.example.TextKey"))
        assertTrue(source.contains("val ANDROID_LOGIN_TITLE: TextKey = TextKey(\"android.login.title\")"))
        assertTrue(source.contains("\"COMMON_ENUM_PERMISSION_STOCK_READ\" to COMMON_ENUM_PERMISSION_STOCK_READ,"))
    }

    @Test
    fun `large key sets are split into chunks`() {
        val keys = (1..600).map { "android.a.k$it" }.toSet()
        val source = writer.builtInResources(keys, listOf("en", "de"))
        assertTrue(source.contains("val languages: List<String> = listOf(\"en\", \"de\")"))
        assertTrue(source.contains("idsPart2(this)"))
        assertTrue(!source.contains("idsPart3"))
        assertTrue(source.contains("\"android.a.k1\" to R.string.android_a_k1,"))
    }
}
