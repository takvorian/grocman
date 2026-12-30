package de.tiktak.grocman.importing.domain;

import org.jspecify.annotations.Nullable;

/** Grocy could not be read. Carries only the reason: nothing Grocy answered and nothing of the request (Q-SEC-9). */
final class GrocyFailure extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final GrocyConnectionStatus status;
    private final @Nullable Integer httpStatus;
    private final transient @Nullable GrocyVersion version;

    GrocyFailure(GrocyConnectionStatus status) {
        this(status, null, null);
    }

    GrocyFailure(GrocyConnectionStatus status, @Nullable Integer httpStatus, @Nullable GrocyVersion version) {
        super(status + (httpStatus == null ? "" : " (HTTP " + httpStatus + ")"));
        this.status = status;
        this.httpStatus = httpStatus;
        this.version = version;
    }

    GrocyConnectionStatus status() {
        return status;
    }

    @Nullable Integer httpStatus() {
        return httpStatus;
    }

    /** The version of a Grocy that is too old. */
    @Nullable GrocyVersion version() {
        return version;
    }
}
