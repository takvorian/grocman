package de.tiktak.grocman.core.storage

import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.security.LockDelay

/** Colour scheme of the app: like the system, or fixed (A00.9, A01.6). */
enum class ColorSchemeChoice { SYSTEM, LIGHT, DARK }

/**
 * The settings that belong to this device (A01.6). Server address, language, colour scheme and the lock delay survive a
 * sign-out; unlocking (A00.11) is switched off by it, because its key goes with the token.
 *
 * @param language the chosen language as BCP-47 code; `null` until the user chooses one
 */
data class DeviceSettings(
    val serverAddress: ServerAddress? = null,
    val language: String? = null,
    val colorScheme: ColorSchemeChoice = ColorSchemeChoice.SYSTEM,
    val unlockEnabled: Boolean = false,
    val lockDelay: LockDelay = LockDelay.DEFAULT,
)
