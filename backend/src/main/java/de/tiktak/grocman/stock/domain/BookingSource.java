package de.tiktak.grocman.stock.domain;

/** Where a transaction came from (FM-BK-1). It follows from how the caller is signed in, never from what it claims. */
public enum BookingSource {
    /** A web session. */
    WEB,
    /** An access token of the app. */
    ANDROID,
    /** Any other access token: scripts, Claude Code. */
    API,
    /** An import (Grocy). */
    IMPORT,
    /** The application itself, without a user. */
    SYSTEM
}
