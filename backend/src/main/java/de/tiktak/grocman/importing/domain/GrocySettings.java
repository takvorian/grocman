package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.setting.domain.SettingCodecs;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

/** FM-SET group {@code import}: how Grocy is reached (W26.2). */
public final class GrocySettings {

    private static final int ADDRESS_MAX_LENGTH = 500;
    private static final int KEY_MAX_LENGTH = 200;
    private static final Set<String> SCHEMES = Set.of("http", "https");

    /** With the path Grocy lies under, if any; empty: none. */
    public static final SettingDefinition<String> ADDRESS = SettingDefinition.global("import.grocyAddress",
            SettingCodecs.text(ADDRESS_MAX_LENGTH, GrocySettings::isAddressOrEmpty,
                    ErrorCodes.FIELD_WEB_ADDRESS_INVALID), "");

    /** Goes only to {@link #ADDRESS}: another address needs the key again. */
    public static final SettingDefinition<String> API_KEY = SettingDefinition
            .secret("import.grocyApiKey", KEY_MAX_LENGTH).sentTo(ADDRESS);

    private GrocySettings() {
    }

    private static boolean isAddressOrEmpty(String text) {
        if (text.isEmpty()) {
            return true;
        }
        try {
            URI address = new URI(text);
            return address.getScheme() != null && SCHEMES.contains(address.getScheme().toLowerCase(Locale.ROOT))
                    && address.getHost() != null && address.getRawUserInfo() == null
                    && address.getRawQuery() == null && address.getRawFragment() == null
                    && text.chars().allMatch(character -> character < 0x80);
        } catch (URISyntaxException noAddress) {
            return false;
        }
    }
}
