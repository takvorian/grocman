package de.tiktak.grocman.i18n.api;

import java.util.Arrays;

/** Conditional requests with {@code If-None-Match} (RFC 9110, 13.1.2). */
final class EntityTags {

    private static final String ANY = "*";
    private static final String WEAK_PREFIX = "W/";

    private EntityTags() {
    }

    /**
     * Whether {@code ifNoneMatch} names {@code entityTag} ({@code *} names every tag). Uses the weak comparison that
     * RFC 9110 prescribes for {@code If-None-Match}: a {@code W/} prefix is ignored.
     */
    static boolean matches(String ifNoneMatch, String entityTag) {
        if (ifNoneMatch == null || ifNoneMatch.isBlank()) {
            return false;
        }
        return Arrays.stream(ifNoneMatch.split(",")).map(String::strip)
                .map(tag -> tag.startsWith(WEAK_PREFIX) ? tag.substring(WEAK_PREFIX.length()) : tag)
                .anyMatch(tag -> tag.equals(ANY) || tag.equals(entityTag));
    }
}
