package de.tiktak.grocman.buildlogic.texts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Q-I18N-8: names derived from text keys. */
class TextKeyNamesTest {

    @Test
    fun `resource name replaces dots`() {
        assertEquals("android_login_serverAddress", TextKeyNames.resourceName("android.login.serverAddress"))
    }

    @Test
    fun `constant name splits camel case and keeps upper snake case segments`() {
        assertEquals("ANDROID_LOGIN_SERVER_ADDRESS", TextKeyNames.constantName("android.login.serverAddress"))
        assertEquals("COMMON_ENUM_PERMISSION_STOCK_READ", TextKeyNames.constantName("common.enum.Permission.STOCK_READ"))
        assertEquals("ANDROID_LOGIN_ERROR_UNREACHABLE", TextKeyNames.constantName("android.login.error.unreachable"))
    }

    @Test
    fun `keys that cannot become a resource name are rejected`() {
        assertFailsWith<IllegalArgumentException> { TextKeyNames.resourceName("android.login-x") }
        assertFailsWith<IllegalArgumentException> { TextKeyNames.resourceName("single") }
        assertFailsWith<IllegalArgumentException> { TextKeyNames.constantName("Android.login") }
    }

    @Test
    fun `clashing names fail`() {
        TextKeyNames.requireDistinct(listOf("android.a.b", "android.a.c"))
        val clash = assertFailsWith<IllegalStateException> {
            TextKeyNames.requireDistinct(listOf("android.a.fooBar", "android.a.foo_bar"))
        }
        assertEquals(true, clash.message!!.contains("android.a.fooBar"))
    }
}
