package de.tiktak.grocman.stock.domain;

import org.jspecify.annotations.Nullable;

/**
 * Where a transaction came from (FM-BK-1). It follows from how the caller is signed in and never from the body of a
 * request; among access tokens a header tells the app from scripts, which nobody can check. Nothing but the display
 * depends on it.
 */
public enum BookingSource {
    /** A web session. */
    WEB,
    /** An access token whose request says that it comes from the app. */
    ANDROID,
    /** Any other access token: scripts, Claude Code. */
    API,
    /** An import (Grocy). */
    IMPORT,
    /** The application itself, without a user. */
    SYSTEM;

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
