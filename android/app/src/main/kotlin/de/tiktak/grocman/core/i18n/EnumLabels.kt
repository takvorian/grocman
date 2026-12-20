package de.tiktak.grocman.core.i18n

import de.tiktak.grocman.core.security.Permission

/**
 * The text key of an enum value of the server (CLAUDE.md: enum values are never shown raw): `common.enum.<EnumName>.<VALUE>`
 * with the backend's enum name. Every label the app shows goes through one [EnumLabel] listed in [EnumLabels.all], so
 * that `TextKeyConsistencyTest` checks that each value has a text in English and German (H7). A missing text falls back
 * like every other text (English, then the key), never to the raw value.
 */
class EnumLabel<E : Enum<E>>(val enumName: String, val values: List<E>) {
    fun key(value: E): TextKey = TextKey("$PREFIX$enumName.${value.name}")

    /** The keys of all [values], for the consistency check. */
    fun keys(): List<TextKey> = values.map(::key)

    private companion object {
        const val PREFIX = "common.enum."
    }
}

/** The server enums the app labels; add one here before showing its values. */
object EnumLabels {
    /** Permissions (Q-SEC-5); the generator's value for unknown permissions of a newer server has no label. */
    val PERMISSION = EnumLabel("Permission", Permission.entries.filterNot { it == Permission.unknown_default_open_api })

    val all: List<EnumLabel<*>> = listOf(PERMISSION)
}

/** The text key of [value]'s label: `enumKey(EnumLabels.PERMISSION, Permission.STOCK_READ)`. */
fun <E : Enum<E>> enumKey(label: EnumLabel<E>, value: E): TextKey = label.key(value)
