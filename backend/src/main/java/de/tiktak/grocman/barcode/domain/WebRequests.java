package de.tiktak.grocman.barcode.domain;

/** The only way this module sends requests to other servers. Tests replace it by a server of their own. */
public interface WebRequests {

    /**
     * Sends a {@code GET} and reads the whole answer, whatever its status. Never call it inside a transaction: it would
     * hold a database connection while waiting.
     *
     * @throws WebFailure when there is no complete answer within the limits of the request
     */
    WebAnswer get(WebCall request) throws WebFailure;
}
