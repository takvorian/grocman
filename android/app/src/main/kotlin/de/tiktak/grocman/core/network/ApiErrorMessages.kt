package de.tiktak.grocman.core.network

import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.ui.UiMessage

/**
 * The one mapping of an [ApiError] to what the user reads (H8); every view model uses it. The server's `detail` is
 * already in the chosen language; without one the status is named.
 */
object ApiErrorMessages {

    /** The message for the whole request. */
    fun general(error: ApiError): UiMessage = when (error) {
        ApiError.NoConnection -> UiMessage.of(TextKeys.ANDROID_COMMON_NO_CONNECTION)
        is ApiError.InvalidResponse -> UiMessage.of(TextKeys.ANDROID_COMMON_UNEXPECTED, error.status.toString())
        is ApiError.Problem -> error.detail?.let(UiMessage::server)
            ?: UiMessage.of(TextKeys.ANDROID_COMMON_UNEXPECTED, error.status.toString())
    }

    /** The server's messages per request field (`errors[{field, message}]`), for the fields of a form. */
    fun fields(error: ApiError): Map<String, UiMessage> =
        (error as? ApiError.Problem)?.fieldErrors.orEmpty().associate { it.field to UiMessage.server(it.message) }
}
