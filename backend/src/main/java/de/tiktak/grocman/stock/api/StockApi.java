package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.ClientHeader;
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
    static final String CLIENT_RULE = ClientHeader.DESCRIPTION;
    static final String CONFLICT_RULE = " 409 CONCURRENT_MODIFICATION when a record involved was changed or deleted "
            + "meanwhile.";
    // Names in purchases and found stock (API-SCRIPT-2).
    static final String NAME_RULE = "For scripts: the name of an active record, compared without case and accents; "
            + "beside its id it is NOT_APPLICABLE. Replaces ";
    static final String NAMES_RULE = "422 NAME_NOT_RESOLVED, judged before the records are looked at, when a name "
            + "does not name exactly one active record: NAME_UNKNOWN, NAME_AMBIGUOUS or REFERENCE_INACTIVE on each such "
            + "name and what it may have meant in candidates. ";
    static final String CHILL_FROM = "Absent: with the chill mode DAYS_BEFORE_DUE it follows a due date that changes; "
            + "otherwise it stays.";
    static final String LEAVE_EMPTY = "Fields the user has left empty on purpose: they get no proposal, while absent "
            + "ones do. Naming a field twice is accepted. ";
    static final String NOT_TO_LEAVE_EMPTY = "(NOT_APPLICABLE on leaveEmpty[i]).";
    static final String EMPTY_FIELD_ERROR = "NOT_APPLICABLE on leaveEmpty[i] (a field that is given as well, or "
            + "cannot be left empty here)";
    static final String COUNTED_FROM_EMPTY = " What counts from an empty field is not proposed either: without "
            + "PURCHASED_ON no date that counts from the purchase, without DUE_DATE no day to chill from that counts "
            + "back from it, without CONTAINER_TYPE no tare. Opening and freezing have a day of their own, that of the "
            + "booking: without PURCHASED_ON their due dates (dueDaysAfterOpen, dueDaysAfterFreezing) are still "
            + "proposed, and a day to chill from that counts back from them.";
    static final String PROPOSED_UNIT = "the purchase unit of the product, else its stock unit. Where the purchase "
            + "unit does not convert for this line, the preview proposes the stock unit, but a booking without a unit "
            + "is refused with CONVERSION_NOT_FOUND on unit.";
    static final String UNIT_ONLY_PROPOSED = "A line without a unit whose purchase unit does not convert is "
            + "shown by the preview in the stock unit but refused by the booking with CONVERSION_NOT_FOUND on unit: "
            + "send the unit the preview has shown.";
    static final String SEEN_VERSION = "The version of the entry the user has seen. Another one is 409 "
            + "CONCURRENT_MODIFICATION on this property, right after STOCK_ENTRY_CLOSED and before every other rule, "
            + "also with preview=true. Absent: the entry is taken as it is now.";
    // Withdrawals, opening, transfer, split and purchase (FM-BK-7 to FM-BK-13).
    static final String FREEZER_RULE = "true: the product goes into a freezer although it is not freezable. Without it "
            + "such a booking is refused with NOT_FREEZABLE on this property (FM-BK-12); a preview shows notFreezable. "
            + "Ignored where nothing gets into a freezer.";
    static final String NOT_FREEZABLE = "It gets into a freezer although the product is not freezable: the booking "
            + "needs confirmNotFreezable.";
    static final String OCCURRED_AT_RULE = "When it happened; absent: now. Up to 5 minutes ahead (a fast clock) counts "
            + "as now, later is DATE_IN_FUTURE.";
    static final String PREVIEW_RULE = "true: only show what would be booked, with all proposals; nothing is booked "
            + "and Idempotency-Key is not needed.";
    static final String PREVIEW_KEY_RULE = "Not needed with preview=true. " + IDEMPOTENCY_RULE;
    static final String PROPOSED_KEY = "The key asked for, else the default key (FM-BK-4). Only a proposal: a booking "
            + "without keyId gets no key.";
    static final String KEY_REQUIRED = "The booking is refused without a key.";
    static final String WHOLE_AMOUNT = "Together with unit; both absent: everything there is, which changes the entry "
            + "itself instead of making a new one.";
    static final String UNIT_RULE = "Id (digits only) or abbreviation; every unit that converts for the product.";
    static final String KEEP_DUE_DATE = "Absent or true: a due date that is left out gets the proposal the preview "
            + "shows. false: it stays as it is, for a form that has shown the proposals already.";
    static final String DIVISION_ERRORS = "400 names every violated rule: UNKNOWN_ID, REFERENCE_INACTIVE, "
            + "UNIT_UNKNOWN, REQUIRED (amount without unit or the other way round), CONVERSION_NOT_FOUND on unit, "
            + "CONVERSION_OUT_OF_RANGE on amount, NEVER_EXPIRES on dueDate, NOT_FREEZABLE on confirmNotFreezable. 422 "
            + "STOCK_ENTRY_CLOSED (used up) and STOCK_AMOUNT_EXCEEDED (not that much left), with the fields in "
            + "errors and, for STOCK_AMOUNT_EXCEEDED, the available amounts in shortages; also with preview=true. ";

    private StockApi() {
    }
}
