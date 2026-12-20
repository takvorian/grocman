package de.tiktak.grocman.core.network

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** D23 / H5: cleartext for home networks, and https trusting system and user-installed certificate authorities. */
class NetworkSecurityConfigTest {

    @Test
    fun `D23 H5 the app trusts system and user certificate authorities and allows cleartext`() {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/network_security_config.xml"))
        val base = document.getElementsByTagName("base-config").item(0) as Element
        val anchors = document.getElementsByTagName("certificates")

        assertEquals("true", base.getAttribute("cleartextTrafficPermitted"))
        assertEquals(setOf("system", "user"), (0 until anchors.length).map { (anchors.item(it) as Element).getAttribute("src") }.toSet())
        assertTrue(File("src/main/AndroidManifest.xml").readText().contains("android:networkSecurityConfig=\"@xml/network_security_config\""))
    }
}
