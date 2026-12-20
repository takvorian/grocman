package de.tiktak.grocman.core.network

import de.tiktak.grocman.core.i18n.TextKey
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.ui.UiMessage

/**
 * The one mapping of an [ApiError] to what the user reads (H8); every view model uses it. The server's `detail` is
 * already in the chosen language; without one the status is named. A screen with errors of its own (sign-in: wrong
 * credentials, lock-out, unreachable address) handles those first and hands every other error to this mapper.
 */
object ApiErrorMessages {

    /**
     * The message for the whole request.
     *
     * @param unexpected the text for an answer without `detail`, with the status as `{0}`; screens shown before
     *   sign-in pass a text that is delivered anonymously (`android.login.*`)
     */
    fun general(error: ApiError, unexpected: TextKey = TextKeys.ANDROID_COMMON_UNEXPECTED): UiMessage = when (error) {
        ApiError.NoConnection -> UiMessage.of(TextKeys.ANDROID_COMMON_NO_CONNECTION)
        is ApiError.ServerUnavailable -> UiMessage.of(TextKeys.ANDROID_COMMON_SERVER_UNAVAILABLE)
        is ApiError.InvalidResponse -> UiMessage.of(unexpected, error.status.toString())
        is ApiError.Problem -> error.detail?.let(UiMessage::server) ?: UiMessage.of(unexpected, error.status.toString())
    }

    /** The server's messages per request field (`errors[{field, message}]`), for the fields of a form. */
    fun fields(error: ApiError): Map<String, UiMessage> =
        (error as? ApiError.Problem)?.fieldErrors.orEmpty().associate { it.field to UiMessage.server(it.message) }
}
