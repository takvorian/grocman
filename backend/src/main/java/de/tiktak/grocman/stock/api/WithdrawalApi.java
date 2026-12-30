package de.tiktak.grocman.stock.api;

/** What consumption and spoilage have in common in the contract (FM-BK-8, FM-BK-9). */
final class WithdrawalApi {

    static final String REFERENCE_RULE = "What it belongs to, together with referenceId: only RECIPE_STEP or "
            + "COOKING for now, INVALID otherwise. It is only stored, not checked.";
    static final String PREVIEW_RULE = StockApi.PREVIEW_RULE + " keyId may be missing, too (keyRequired "
            + "says whether the booking needs it), and what is not in stock is shown as data, no error.";
    static final String ERRORS = "400 names every violated rule on lines[i].…: REQUIRED (also keyId when the key type "
            + "requires one), UNKNOWN_ID, INVALID, UNIT_UNKNOWN, REFERENCE_INACTIVE (unit), CONVERSION_NOT_FOUND on "
            + "unit, CONVERSION_OUT_OF_RANGE on amount. 422 STOCK_ENTRY_CLOSED on stockEntryId (used up), also with "
            + "preview=true; it is reported before every other rule except the form of the single values (JSON types, "
            + "digits, amounts above 0, storable text) and the Idempotency-Key. 422 STOCK_AMOUNT_EXCEEDED "
            + "on amount (the entry named has less; the next one is never taken instead)";
    static final String SHORTAGES = ", with the available amount of each line in shortages.";

    private WithdrawalApi() {
    }
}
