package de.tiktak.grocman.buildlogic.texts

/** Names derived from a text key (`android.login.serverAddress`): Android resource name and Kotlin constant. */
object TextKeyNames {

    private val WORD_BOUNDARY = Regex("(?<=[a-z0-9])(?=[A-Z])")
    private val VALID_KEY = Regex("^[a-z][a-zA-Z0-9]*(\\.[A-Za-z0-9_]+)+$")

    /** `android.login.serverAddress` → `android_login_serverAddress`. */
    fun resourceName(key: String): String = validated(key).replace('.', '_')

    /** `android.login.serverAddress` → `ANDROID_LOGIN_SERVER_ADDRESS`. */
    fun constantName(key: String): String =
        validated(key).split('.').joinToString("_") { segment -> segment.replace(WORD_BOUNDARY, "_").uppercase() }

    /** Fails when two keys map to the same resource or constant name. */
    fun requireDistinct(keys: Collection<String>) {
        listOf(::resourceName, ::constantName).forEach { naming ->
            keys.groupBy(naming).values.firstOrNull { it.size > 1 }?.let { clash ->
                error("Text keys $clash map to the same name ${naming(clash.first())}")
            }
        }
    }

    private fun validated(key: String): String {
        require(VALID_KEY.matches(key)) { "Text key $key cannot be turned into a resource name" }
        return key
    }
}
