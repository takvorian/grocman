package de.tiktak.grocman.core.network

import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.ui.UiMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** H8 / API-C-5: the one mapping of API errors to messages. */
class ApiErrorMessagesTest {

    @Test
    fun `H8 no connection, an invalid answer and a problem each get their message`() {
        assertEquals(UiMessage.of(TextKeys.ANDROID_COMMON_NO_CONNECTION), ApiErrorMessages.general(ApiError.NoConnection))
        assertEquals(UiMessage.of(TextKeys.ANDROID_COMMON_UNEXPECTED, "200"), ApiErrorMessages.general(ApiError.InvalidResponse(200)))
        assertEquals(UiMessage.server("Nope"), ApiErrorMessages.general(ApiError.Problem(409, "X", "Nope")))
        assertEquals(UiMessage.of(TextKeys.ANDROID_COMMON_UNEXPECTED, "500"), ApiErrorMessages.general(ApiError.Problem(500, null, null)))
        // H5: a proxy's 502-504 is "not reachable at the moment", not "something went wrong".
        assertEquals(UiMessage.of(TextKeys.ANDROID_COMMON_SERVER_UNAVAILABLE), ApiErrorMessages.general(ApiError.ServerUnavailable(502)))
        // Screens before sign-in name their own, anonymously delivered text.
        assertEquals(
            UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_UNEXPECTED, "500"),
            ApiErrorMessages.general(ApiError.Problem(500, null, null), unexpected = TextKeys.ANDROID_LOGIN_ERROR_UNEXPECTED),
        )
    }

    @Test
    fun `H8 field errors are the server's messages by field`() {
        val problem = ApiError.Problem(400, "VALIDATION_FAILED", "Invalid", listOf(FieldProblem("newPassword", "SIZE", "Too short")))

        assertEquals(mapOf("newPassword" to UiMessage.server("Too short")), ApiErrorMessages.fields(problem))
        assertTrue(ApiErrorMessages.fields(ApiError.NoConnection).isEmpty())
    }
}
