package de.tiktak.grocman.barcode.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Finds the key and the header values of a configured service in what it answers (Q-SEC-9): some services repeat them.
 *
 * <p>The test with a barcode shows none of them ({@link #hide}). The lookup drops only what holds a credential
 * ({@link #holdsCredential}): the value of another header may be an ordinary word of the answer, such as {@code de} or
 * {@code product}.
 *
 * <p>A value shorter than {@value #SHORTEST} characters is not looked for. It protects nothing, anybody could try all
 * of them, and hiding every {@code 1} would leave no readable answer.
 */
final class SecretMask {

    static final String HIDDEN = "***";
    static final int SHORTEST = 4;
    /** A header whose name contains one of these carries a credential, such as {@code Authorization}. */
    static final Set<String> CREDENTIAL_NAMES = Set.of("auth", "cookie", "key", "password", "secret", "session",
            "token");

    private final Set<String> secrets;
    private final Set<String> credentials;

    /** @param headers names and plain values */
    SecretMask(@Nullable String key, Map<String, String> headers) {
        List<String> all = new ArrayList<>();
        List<String> granting = new ArrayList<>();
        headers.forEach((name, value) -> {
            List<String> forms = List.of(value, withoutScheme(value));
            all.addAll(forms);
            if (isCredential(name)) {
                granting.addAll(forms);
            }
        });
        if (key != null) {
            all.add(key);
            granting.add(key);
        }
        secrets = searchable(all);
        credentials = searchable(granting);
    }

    private static boolean isCredential(String headerName) {
        String name = headerName.toLowerCase(Locale.ROOT);
        return CREDENTIAL_NAMES.stream().anyMatch(name::contains);
    }

    /** {@code Bearer abc}: a service that complains about a token names only {@code abc}. */
    private static String withoutScheme(String headerValue) {
        return headerValue.substring(headerValue.indexOf(' ') + 1);
    }

    private static Set<String> searchable(Collection<String> values) {
        return values.stream().filter(value -> value.length() >= SHORTEST)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The text with every secret replaced, however it is encoded. */
    String hide(String text) {
        return hide(text, secrets);
    }

    /** Whether the text holds the key or the value of a header that carries a credential. */
    boolean holdsCredential(String text) {
        return !hide(text, credentials).equals(text);
    }

    private static String hide(String text, Set<String> hidden) {
        if (hidden.isEmpty()) {
            return text;
        }
        int[] ends = new int[text.length() + 1];
        // a secret may itself look encoded ("100%25"), so the text is also searched as it is
        for (DecodedText form : List.of(DecodedText.of(text), DecodedText.literal(text))) {
            hidden.forEach(secret -> form.find(secret, ends));
        }
        return DecodedText.replace(text, ends, HIDDEN);
    }
}
