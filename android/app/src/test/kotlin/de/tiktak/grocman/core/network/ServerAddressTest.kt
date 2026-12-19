package de.tiktak.grocman.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A01.1: the server address is validated and normalised; plain HTTP is allowed but marked as not secure. */
class ServerAddressTest {

    @Test
    fun `A01_1 without scheme https is assumed`() {
        val address = ServerAddress.parse("  grocman.example.org ")!!
        assertEquals("https://grocman.example.org", address.value)
        assertEquals("https://grocman.example.org/", address.baseUrl)
        assertTrue(address.isSecure)
        assertEquals(address.value, address.toString())
    }

    @Test
    fun `A01_1 scheme and host are normalised, port and path are kept`() {
        val address = ServerAddress.parse("HTTP://GrocMan.Example.org:8080//home//grocman/")!!
        assertEquals("http://grocman.example.org:8080/home/grocman", address.value)
        assertEquals("http://grocman.example.org:8080/home/grocman/", address.baseUrl)
        assertFalse(address.isSecure)
    }

    @Test
    fun `A01_1 equal addresses are equal`() {
        assertEquals(ServerAddress.parse("example.org/"), ServerAddress.parse("https://example.org"))
    }

    @Test
    fun `A01_1 unusable addresses are rejected`() {
        listOf(
            "",
            "   ",
            "exa mple.org",
            "ftp://example.org",
            "https://user:secret@example.org",
            "https://example.org/?a=1",
            "https://example.org/#top",
            "https://",
        ).forEach { assertNull(it, ServerAddress.parse(it)) }
    }
}
