package de.tiktak.grocman.i18n.domain;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The scope of a text key, its first segment (Q-I18N, D2): {@code web.}, {@code android.}, {@code server.} and the
 * shared {@code common.}, which is delivered with {@code web} and {@code android}. In query parameters a scope is
 * written in lower case, like the key prefix ({@code scope=web}).
 */
public enum KeyScope {
    WEB,
    ANDROID,
    SERVER,
    COMMON;

    /** Second segment of the keys an anonymous client may load (Q-SEC-1): the texts of the sign-in page. */
    private static final String LOGIN_AREA = "login.";
    /** Second segment of the shared keys an anonymous client may load: application name and the like. */
    private static final String APP_AREA = "app.";

    /** The key prefix, e.g. {@code web.}. */
    public String prefix() {
        return parameterValue() + ".";
    }

    /** The value in query parameters, e.g. {@code web}. */
    public String parameterValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Whether texts of this scope are delivered to clients ({@code web} and {@code android}). */
    public boolean isClientScope() {
        return this == WEB || this == ANDROID;
    }

    /** The key prefixes delivered for this client scope: signed in, or anonymous (only the sign-in page). */
    public List<String> deliveredPrefixes(boolean signedIn) {
        if (signedIn) {
            return List.of(prefix(), COMMON.prefix());
        }
        return List.of(prefix() + LOGIN_AREA, COMMON.prefix() + APP_AREA);
    }

    /** The scope written as in a query parameter ({@code web}); empty for anything else. */
    public static Optional<KeyScope> fromParameter(String value) {
        return Arrays.stream(values()).filter(scope -> scope.parameterValue().equals(value)).findFirst();
    }

    /** The scope of a key; empty for a key without a known scope. */
    public static Optional<KeyScope> of(String key) {
        return Arrays.stream(values()).filter(scope -> key.startsWith(scope.prefix())).findFirst();
    }

    /** The area of a key, its second segment ({@code web.login.submit} → {@code login}); empty if there is none. */
    public static String areaOf(String key) {
        String[] segments = key.split("\\.", -1);
        return segments.length > 1 ? segments[1] : "";
    }
}
