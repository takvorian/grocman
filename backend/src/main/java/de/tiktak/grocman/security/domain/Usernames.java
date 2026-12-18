package de.tiktak.grocman.security.domain;

import java.text.Normalizer;
import java.util.Locale;

/** User names are unique and compared case-insensitively through a stored normalised form. */
public final class Usernames {

    /** Longest user name (columns {@code username}, {@code normalized_username}). */
    public static final int MAX_LENGTH = 100;

    private Usernames() {
    }

    /** Compatibility-normalised (NFKC), without surrounding white space, in lower case. */
    public static String normalize(String username) {
        return Normalizer.normalize(username.strip(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }
}
