package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The address of a freely configured service (FM-BC-6): a complete web address with the placeholder {@value #BARCODE}
 * and, for services that expect their key in the address, {@value #KEY} (D34 (f)), both only after the host.
 */
final class ServiceAddress {

    static final String BARCODE = "{barcode}";
    static final String KEY = "{key}";
    static final int MAX_LENGTH = 1000;
    private static final String SAMPLE = "0";
    private static final Set<String> SCHEMES = Set.of("http", "https");
    private static final int HTTP_PORT = 80;
    private static final int HTTPS_PORT = 443;
    private static final String UNRESERVED = "-._~";

    private ServiceAddress() {
    }

    /** The field code of what is wrong with {@code template}. */
    static Optional<String> violation(String template) {
        if (!template.contains(BARCODE)) {
            return Optional.of(ErrorCodes.FIELD_BARCODE_PLACEHOLDER_MISSING);
        }
        return parsed(template).filter(ServiceAddress::isComplete)
                .filter(address -> placeholdersFollowHost(template)).isPresent() ? Optional.empty()
                : Optional.of(ErrorCodes.FIELD_SERVICE_ADDRESS_INVALID);
    }

    private static Optional<URI> parsed(String template) {
        try {
            return Optional.of(fill(template, SAMPLE, SAMPLE));
        } catch (IllegalArgumentException notAnAddress) {
            return Optional.empty();
        }
    }

    private static boolean isComplete(URI address) {
        return address.getScheme() != null && SCHEMES.contains(address.getScheme().toLowerCase(Locale.ROOT))
                && address.getHost() != null && address.getUserInfo() == null && address.getFragment() == null;
    }

    /** The host with its port may not depend on what is filled in. */
    private static boolean placeholdersFollowHost(String template) {
        int host = template.indexOf("//") + 2;
        int end = host;
        while (end < template.length() && "/?".indexOf(template.charAt(end)) < 0) {
            end++;
        }
        return !template.substring(0, end).contains("{");
    }

    static boolean needsKey(String template) {
        return template.contains(KEY);
    }

    /** @throws IllegalArgumentException when the result is no address */
    static URI fill(String template, String barcode, @Nullable String key) {
        return URI.create(template.replace(BARCODE, barcode).replace(KEY, key == null ? "" : percentEncoded(key)));
    }

    /** Scheme, host and port of an address: where a request, and the secrets in it, go. */
    static String origin(String template) {
        return origin(fill(template, SAMPLE, SAMPLE));
    }

    static String origin(URI address) {
        String scheme = address.getScheme().toLowerCase(Locale.ROOT);
        int port = address.getPort() >= 0 ? address.getPort() : scheme.equals("https") ? HTTPS_PORT : HTTP_PORT;
        return scheme + "://" + address.getHost().toLowerCase(Locale.ROOT) + ":" + port;
    }

    /** Everything but letters, digits and {@code -._~}, so that a key never changes the structure of the address. */
    static String percentEncoded(String text) {
        StringBuilder encoded = new StringBuilder();
        for (byte value : text.getBytes(StandardCharsets.UTF_8)) {
            char character = (char) (value & 0xFF);
            boolean plain = character >= 'a' && character <= 'z' || character >= 'A' && character <= 'Z'
                    || character >= '0' && character <= '9' || UNRESERVED.indexOf(character) >= 0;
            encoded.append(plain ? String.valueOf(character) : String.format(Locale.ROOT, "%%%02X", (int) character));
        }
        return encoded.toString();
    }
}
