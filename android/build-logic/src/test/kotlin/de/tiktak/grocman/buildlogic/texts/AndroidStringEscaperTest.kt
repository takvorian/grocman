package de.tiktak.grocman.buildlogic.texts

import kotlin.test.Test
import kotlin.test.assertEquals

/** D20 / Q-I18N-4: every text reaches `getString` unchanged; the round trip through aapt2 is in TextResourceRoundTripTest. */
class AndroidStringEscaperTest {

    @Test
    fun `D20 wraps the text in double quotes so that blanks and line breaks survive`() {
        assertEquals("\"  two  blanks  \"", AndroidStringEscaper.escape("  two  blanks  "))
        assertEquals("\"one\\ntwo\"", AndroidStringEscaper.escape("one\ntwo"))
        assertEquals("\"a\\tb\"", AndroidStringEscaper.escape("a\tb"))
    }

    @Test
    fun `D20 escapes the characters aapt2 interprets`() {
        assertEquals("\"\\\\ \\\" \\' \\@ \\?\"", AndroidStringEscaper.escape("\\ \" ' @ ?"))
    }

    @Test
    fun `D20 writes markup characters as XML entities`() {
        assertEquals("\"&lt;b\\u003e &amp;amp;\"", AndroidStringEscaper.escape("<b> &amp;"))
        // H7: `]]>` must not reach the merged XML, which writes `&gt;` back as `>`.
        assertEquals("\"]]\\u003e\"", AndroidStringEscaper.escape("]]>"))
    }

    @Test
    fun `D20 leaves percent signs, placeholders and other characters alone`() {
        assertEquals("\"100 % {0} | \$ ÄÖü 漢字 😀\"", AndroidStringEscaper.escape("100 % {0} | \$ ÄÖü 漢字 😀"))
    }

    @Test
    fun `D20 writes other control characters as unicode escapes`() {
        assertEquals("\"a\\u0007b\\u007fc\\u000dd\"", AndroidStringEscaper.escape("a\u0007b\u007Fc\rd"))
    }
}
