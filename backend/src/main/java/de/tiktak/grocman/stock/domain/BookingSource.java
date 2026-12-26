package de.tiktak.grocman.stock.domain;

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
    SYSTEM
}
