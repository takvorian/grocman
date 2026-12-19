package de.tiktak.grocman.core.storage

import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.security.LockDelay

/** Colour scheme of the app: like the system, or fixed (A00.9, A01.6). */
enum class ColorSchemeChoice { SYSTEM, LIGHT, DARK }

/**
 * The settings that belong to this device (A01.6) and survive a sign-out: server address, language, colour scheme
 * and the unlock settings (A00.11).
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
