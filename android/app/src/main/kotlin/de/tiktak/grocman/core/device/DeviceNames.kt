package de.tiktak.grocman.core.device

/** The name under which the app's token is listed in the web profile (Q-SEC-3, A01.1). */
object DeviceNames {

    /** Server limit of the token name (`deviceName`, at most 100 characters). */
    const val MAX_LENGTH = 100
    private const val FALLBACK = "Android"

    /** `Google` + `Pixel 9` → `Google Pixel 9`; the manufacturer is not repeated when the model already names it. */
    fun of(device: DeviceInfo): String {
        val manufacturer = device.manufacturer.trim()
        val model = device.model.trim()
        val name = when {
            model.isEmpty() -> manufacturer
            manufacturer.isEmpty() || model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "${manufacturer.replaceFirstChar(Char::titlecase)} $model"
        }
        return name.ifEmpty { FALLBACK }.take(MAX_LENGTH)
    }
}
