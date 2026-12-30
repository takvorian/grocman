package de.tiktak.grocman.barcode.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Finds the key and the header values of a configured service, or of an application that is imported from, in what it
 * answers (Q-SEC-9): some services repeat them.
 *
 * <p>The test with a barcode shows none of them ({@link #hide}). The lookup drops only what holds a credential
 * ({@link #holdsCredential}): the value of another header may be an ordinary word of the answer, such as {@code de} or
 * {@code product}.
 *
 * <p>A value shorter than {@value #SHORTEST} characters is not looked for. It protects nothing, anybody could try all
 * of them, and hiding every {@code 1} would leave no readable answer.
 */
public final class SecretMask {

    static final String HIDDEN = "***";
    static final int SHORTEST = 4;
    /** A header whose name contains one of these carries a credential, such as {@code Authorization}. */
    static final Set<String> CREDENTIAL_NAMES = Set.of("auth", "cookie", "credential", "key", "passwd", "password",
            "pwd", "secret", "session", "signature", "token");
    /** What stands before the credential in an {@code Authorization} header: words, no secrets. */
    private static final Set<String> SCHEMES = Set.of("apikey", "basic", "bearer", "digest", "token");
    private static final Pattern PART_SEPARATOR = Pattern.compile("[;,\\s]+");
    /** The equals signs at the end of a Base64 text do not make it one. */
    private static final Pattern NAMED_VALUE = Pattern.compile("[^=]+=(?<value>[^=].*)");
    private static final Pattern QUOTES = Pattern.compile("^\"|\"$");

    private final Set<String> secrets;
    private final Set<String> credentials;

    /** @param headers names and plain values */
    public SecretMask(@Nullable String key, Map<String, String> headers) {
        List<String> all = new ArrayList<>();
        List<String> granting = new ArrayList<>();
        headers.forEach((name, value) -> {
            all.addAll(List.of(value, afterFirstWord(value)));
            if (isCredential(name)) {
                granting.add(value);
                granting.addAll(parts(value));
            }
        });
        if (key != null) {
            granting.add(key);
        }
        all.addAll(granting);
        secrets = searchable(all);
        credentials = searchable(granting);
    }

    private static boolean isCredential(String headerName) {
        String name = headerName.toLowerCase(Locale.ROOT);
        return CREDENTIAL_NAMES.stream().anyMatch(name::contains);
    }

    /** {@code Bearer abc}: a service that complains about a token names only {@code abc}. */
    private static String afterFirstWord(String headerValue) {
        return headerValue.substring(headerValue.indexOf(' ') + 1);
    }

    /** The values in {@code session=abc; lang=de} or {@code Token token="abc"}: a service may repeat just one. */
    private static List<String> parts(String headerValue) {
        return PART_SEPARATOR.splitAsStream(headerValue)
                .filter(part -> !SCHEMES.contains(part.toLowerCase(Locale.ROOT)))
                .map(part -> {
                    Matcher named = NAMED_VALUE.matcher(part);
                    return QUOTES.matcher(named.matches() ? named.group("value") : part).replaceAll("");
                }).toList();
    }

    private static Set<String> searchable(Collection<String> values) {
        return values.stream().filter(value -> value.length() >= SHORTEST)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The text with every secret replaced, however it is encoded. */
    public String hide(String text) {
        return hide(text, secrets);
    }

    /** Whether the text holds the key or the value of a header that carries a credential. */
    public boolean holdsCredential(String text) {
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
