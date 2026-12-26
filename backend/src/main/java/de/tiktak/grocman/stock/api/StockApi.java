package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.stock.domain.BookingRequests;

/** What the stock endpoints have in common. */
final class StockApi {

    static final String IDEMPOTENCY_KEY = BookingRequests.HEADER;
    static final String IDEMPOTENCY_RULE = "A UUID the client makes for this action (FM-BK-6); required, 400 REQUIRED "
            + "or INVALID on Idempotency-Key otherwise. The same request with the same key by the same user returns "
            + "the first answer and books nothing; another request with it is refused with 409 IDEMPOTENCY_KEY_REUSED. "
            + "Keys are kept for 30 days; a refused request leaves none behind, so it can be repeated.";
    static final String UUID_FORMAT = "uuid";
    /** Status and description of a successful booking; it answers {@code BookingAnswer}, which has no schema. */
    static final String OK = "200";
    static final String BOOKED = "OK";
    static final String CLIENT_RULE = "ANDROID: the booking gets the source ANDROID (FM-BK-1). Sent by the app; it "
            + "counts only together with an access token, any other value is ignored. Without it the source of a "
            + "token is API; a web session is always WEB.";
    static final String CONFLICT_RULE = " 409 CONCURRENT_MODIFICATION when a record involved was changed or deleted "
            + "meanwhile.";

    private StockApi() {
    }
}
