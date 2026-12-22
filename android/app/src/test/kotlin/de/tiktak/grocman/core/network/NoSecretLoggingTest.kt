package de.tiktak.grocman.core.network

import de.tiktak.grocman.core.network.generated.models.TokenSignInResponse
import de.tiktak.grocman.core.session.SignInResult
import de.tiktak.grocman.testing.BackendTexts
import de.tiktak.grocman.testing.ServerJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * H8 / Q-SEC-3, like the backend's `SecretRecordsTest`: tokens and passwords never reach a log. Main code has no log
 * output at all (no `Log.`, `println`, `System.out`/`err`, `printStackTrace`, HTTP logging interceptor), and own types
 * that carry a secret out of the generated model hide it in `toString`.
 */
class NoSecretLoggingTest {

    private val logging = Regex("""\bLog\.[a-z]+\(|\bprintln\(|\bprint\(|System\.(out|err)|printStackTrace|HttpLoggingInterceptor|\bTimber\b""")

    @Test
    fun `H8 main code writes no log output`() {
        val findings = BackendTexts.sourceDirectory.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) -> logging.containsMatchIn(line) }
                    .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
            }
            .toList()
        assertEquals(emptyList<String>(), findings)
    }

    @Test
    fun `N7 main code imports no logging API, also not under an alias`() {
        val loggingImport = Regex("""^import\s+(android\.util\.Log\b|java\.util\.logging\.|org\.slf4j\.|timber\.|okhttp3\.logging\.)""")
        val findings = BackendTexts.sourceDirectory.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file -> file.readLines().filter { loggingImport.containsMatchIn(it.trim()) }.map { "${file.name}: ${it.trim()}" } }
            .toList()
        assertEquals(emptyList<String>(), findings)
        assertTrue(loggingImport.containsMatchIn("import android.util.Log as L"))
        assertTrue(loggingImport.containsMatchIn("import org.slf4j.LoggerFactory"))
    }

    @Test
    fun `H8 a successful sign-in does not show the token`() {
        val response = ApiJson.json.decodeFromString(TokenSignInResponse.serializer(), ServerJson.tokenSignIn(token = "gms_secret"))

        assertFalse(SignInResult.Success(response).toString().contains("gms_secret"))
    }

    @Test
    fun `H8 a session report does not show the token`() {
        assertEquals("SessionReport(TOKEN_REJECTED)", SessionReport(SessionEvent.TOKEN_REJECTED, "gms_secret", passwordChanges = 0).toString())
    }
}
