package de.tiktak.grocman.stock.domain;

import org.jspecify.annotations.Nullable;

/**
 * Where a transaction came from (FM-BK-1). It follows from how the caller is signed in and never from the body of a
 * request; among access tokens a header tells the app from scripts, which nobody can check. Only the two sources of an
 * import mean more than the display: such a transaction cannot be reversed (FM-IMP-3), and the present stock an import
 * brings counts in no sum ({@link JournalPart}).
 */
public enum BookingSource {
    /** A web session. */
    WEB,
    /** An access token whose request says that it comes from the app. */
    ANDROID,
    /** Any other access token: scripts, Claude Code. */
    API,
    /** A booking that was imported as such; it counts like one of its type. No import writes any: history stays behind. */
    IMPORT,
    /** The present stock an import brings, or brings up to date (FM-IMP-3): nothing happened in the household. */
    IMPORT_STOCK,
    /** The application itself, without a user. */
    SYSTEM;

    /** Whether another system says it: what is wrong there is corrected, not reversed (FM-IMP-3). */
    boolean isImport() {
        return this == IMPORT || this == IMPORT_STOCK;
    }

    /**
     * The source of a request.
     *
     * @param accessToken whether it was signed in with an access token
     * @param client how the caller names itself
     */
    public static BookingSource of(boolean accessToken, @Nullable String client) {
        if (!accessToken) {
            return WEB;
        }
        return ANDROID.name().equals(client) ? ANDROID : API;
    }
}
