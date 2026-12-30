package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.setting.domain.SettingCodecs;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** FM-SET group {@code import}: how Grocy is reached (W26.2). */
public final class GrocySettings {

    private static final int ADDRESS_MAX_LENGTH = 500;
    private static final int KEY_MAX_LENGTH = 200;
    /** The schemes with the port each of them means without naming it. */
    private static final Map<String, Integer> DEFAULT_PORTS = Map.of("http", 80, "https", 443);
    private static final int NO_PORT = -1;
    private static final int MAX_PORT = 65_535;
    private static final int NOT_ASCII = 0x80;

    /** With the path Grocy lies under, if any; empty: none. */
    public static final SettingDefinition<String> ADDRESS = SettingDefinition.global("import.grocyAddress",
            SettingCodecs.canonicalText(ADDRESS_MAX_LENGTH, GrocySettings::canonicalAddress,
                    ErrorCodes.FIELD_WEB_ADDRESS_INVALID), "");

    /** Goes only to {@link #ADDRESS}: another address needs the key again. */
    public static final SettingDefinition<String> API_KEY = SettingDefinition
            .secret("import.grocyApiKey", KEY_MAX_LENGTH).sentTo(ADDRESS);

    private GrocySettings() {
    }

    /**
     * The address as it is stored: scheme and host in lower case, the port only when it is not the one the scheme means
     * anyway, the path as entered. Empty for what no request can be sent to; a host with an underscore is none,
     * one with a zone ({@code %}) only a machine beside this one would understand.
     */
    private static Optional<String> canonicalAddress(String text) {
        if (text.isEmpty()) {
            return Optional.of(text);
        }
        try {
            URI address = new URI(text);
            if (!isUsable(address) || !text.chars().allMatch(character -> character < NOT_ASCII)) {
                return Optional.empty();
            }
            String scheme = address.getScheme().toLowerCase(Locale.ROOT);
            boolean named = address.getPort() != NO_PORT && address.getPort() != DEFAULT_PORTS.get(scheme);
            String port = named ? ":" + address.getPort() : "";
            return Optional.of(scheme + "://"
                    + address.getHost().toLowerCase(Locale.ROOT) + port + address.getRawPath());
        } catch (URISyntaxException noAddress) {
            return Optional.empty();
        }
    }

    private static boolean isUsable(URI address) {
        return address.getScheme() != null && DEFAULT_PORTS.containsKey(address.getScheme().toLowerCase(Locale.ROOT))
                && address.getHost() != null && address.getHost().indexOf('%') < 0
                && (address.getPort() == NO_PORT || address.getPort() >= 1 && address.getPort() <= MAX_PORT)
                && address.getRawUserInfo() == null && address.getRawQuery() == null
                && address.getRawFragment() == null;
    }
}
