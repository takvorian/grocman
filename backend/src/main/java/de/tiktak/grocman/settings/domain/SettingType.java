package de.tiktak.grocman.settings.domain;

/**
 * Value type of a setting as the API reports it (FM-SET, W23.1); tells clients which input to show and which JSON type
 * the value has.
 */
public enum SettingType {
    /** JSON string. */
    TEXT,
    /** JSON integer. */
    INTEGER,
    /** JSON number. */
    DECIMAL,
    /** JSON boolean. */
    BOOLEAN,
    /** JSON string, one of {@code allowedValues}, shown as it is. */
    CHOICE,
    /** JSON string, one of {@code allowedValues}; label {@code common.enum.<enumName>.<VALUE>}. */
    ENUM,
    /** JSON array of strings from {@code allowedValues}, each at most once; labels as for {@link #ENUM}. */
    ENUM_SET,
    /** JSON string {@code HH:MM}. */
    TIME_OF_DAY,
    /** JSON string, a region time zone such as {@code Europe/Berlin}. */
    TIME_ZONE,
    /** JSON string, an ISO 4217 currency code such as {@code EUR}. */
    CURRENCY,
    /** JSON string written only; never returned, only whether one is stored (Q-SEC-9, W23.4). */
    SECRET
}
