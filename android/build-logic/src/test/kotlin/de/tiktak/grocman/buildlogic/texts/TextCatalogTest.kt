package de.tiktak.grocman.buildlogic.texts

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Q-I18N-4: the built-in texts are read from the backend text files. */
class TextCatalogTest {

    private val directory: File = Files.createTempDirectory("texts").toFile().apply { deleteOnExit() }

    private fun file(name: String, content: String): File =
        File(directory, name).apply { writeText(content, Charsets.UTF_8) }

    @Test
    fun `Q-I18N-4 keeps only the requested prefixes, English first`() {
        val catalog = TextCatalog.read(
            listOf(
                file("a_de.properties", "android.x.y=Deutsch\nweb.x.y=Web\n"),
                file("a_en.properties", "android.x.y=English\ncommon.app.name=GrocMan\nserver.error.X=no\n"),
                file("b_pt-BR.properties", "android.x.y=Português\n"),
            ),
            listOf("android.", "common."),
        )
        assertEquals(listOf("en", "de", "pt-BR"), catalog.languages)
        assertEquals(sortedSetOf("android.x.y", "common.app.name"), catalog.allKeys)
        assertEquals("Deutsch", catalog.texts.getValue("de").getValue("android.x.y"))
        assertEquals(mapOf("android.x.y" to "English", "common.app.name" to "GrocMan"), catalog.texts.getValue("en"))
    }

    @Test
    fun `Q-I18N-4 reads UTF-8 and properties escapes like the backend`() {
        val parsed = TextCatalog.parse(file("c_en.properties", "\uFEFFandroid.a.b=Grüße \\u00e4 it's\\n2\nandroid.a.c=  x\\  \n"))
        assertEquals("Grüße ä it's\n2", parsed["android.a.b"])
        assertEquals("x  ", parsed["android.a.c"])
    }

    @Test
    fun `invalid UTF-8 fails`() {
        val broken = File(directory, "d_en.properties").apply { writeBytes(byteArrayOf('a'.code.toByte(), '='.code.toByte(), 0xC3.toByte())) }
        assertFailsWith<java.nio.charset.CharacterCodingException> { TextCatalog.parse(broken) }
    }

    @Test
    fun `malformed escape fails with the file name`() {
        val failure = assertFailsWith<IllegalStateException> { TextCatalog.parse("a=\\uZZZZ", "e_en.properties") }
        assertTrue(failure.message!!.contains("e_en.properties"))
    }

    @Test
    fun `a key in two files of one language fails`() {
        assertFailsWith<IllegalStateException> {
            TextCatalog.read(listOf(file("f_en.properties", "android.a.b=1"), file("g_en.properties", "android.a.b=2")), listOf("android."))
        }
    }

    @Test
    fun `missing English and unexpected file names fail`() {
        assertFailsWith<IllegalStateException> { TextCatalog.read(listOf(file("h_de.properties", "android.a.b=1")), listOf("android.")) }
        assertFailsWith<IllegalStateException> { TextCatalog.read(listOf(file("texts.properties", "android.a.b=1")), listOf("android.")) }
    }
}
