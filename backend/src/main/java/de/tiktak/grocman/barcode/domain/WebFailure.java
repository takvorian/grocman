package de.tiktak.grocman.barcode.domain;

/**
 * A request without a complete answer. Carries nothing but the reason: the messages of the HTTP client name the
 * address, which can hold a key (D34, Q-SEC-9).
 */
public class WebFailure extends Exception {

    private static final long serialVersionUID = 1L;

    private final LookupFailure reason;

    public WebFailure(LookupFailure reason) {
        super(reason.name());
        this.reason = reason;
    }

    public LookupFailure reason() {
        return reason;
    }
}
