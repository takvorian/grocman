package de.tiktak.grocman.settings.domain;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.Currency;

/**
 * The settings of the groups "Allgemein" and "je Benutzer" (FM-SET, W23.1, W23.5) that belong to the settings module
 * itself. The default language is not a setting: it is part of the languages of the i18n module. "Hinweise" (which
 * notifications a user receives, FM-N-2) are declared by the notification module, which owns the events.
 */
public final class GeneralSettings {

    /** Q-NF-5: time zone of the household. */
    public static final SettingDefinition<ZoneId> TIME_ZONE = SettingDefinition
            .global("general.timeZone", SettingCodecs.timeZone(), ZoneId.of("Europe/Berlin")).readableByAll();

    /** Q-NF-5: currency of prices. */
    public static final SettingDefinition<Currency> CURRENCY = SettingDefinition
            .global("general.currency", SettingCodecs.currency(), Currency.getInstance("EUR")).readableByAll();

    /** First day of the week in calendars and the meal plan. */
    public static final SettingDefinition<DayOfWeek> WEEK_START = SettingDefinition
            .global("general.weekStart", SettingCodecs.enumValue(DayOfWeek.class), DayOfWeek.SATURDAY).readableByAll();

    /** Q-UX-6, FM-SET "Farbschema-Vorgabe": colour scheme of users who have not chosen one. */
    public static final SettingDefinition<ColorScheme> COLOR_SCHEME = SettingDefinition
            .global("general.colorScheme", SettingCodecs.enumValue(ColorScheme.class), ColorScheme.SYSTEM)
            .readableByAll();

    /** W23.5: the user's own colour scheme; unset = {@link #COLOR_SCHEME}. */
    public static final SettingDefinition<ColorScheme> USER_COLOR_SCHEME = SettingDefinition
            .perUser("user.colorScheme", SettingCodecs.enumValue(ColorScheme.class), null);

    private GeneralSettings() {
    }
}
