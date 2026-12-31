package de.tiktak.grocman.importing.domain;

/** The messages of a run and the hints of a preview; text {@code server.import.message.<CODE>}. */
enum ImportMessageCode {

    /** {0} version of this Grocy, {1} the newest one GrocMan was tested with. */
    GROCY_VERSION_NEWER(ImportMessageLevel.INFO),
    /** {0} address it was read from now, {1} the one the records known so far came from. */
    SOURCE_ADDRESS_CHANGED(ImportMessageLevel.WARNING),
    /** Whatever the address is now: {0} the one of the last run that saved some among those of another. */
    SOURCE_ADDRESSES_MIXED(ImportMessageLevel.WARNING),
    GROCY_CHANGED_WHILE_READING(ImportMessageLevel.WARNING),
    /** {0} name of the record it becomes one with, {1} its number in the source. */
    MERGED_BY_NAME(ImportMessageLevel.INFO),
    /** {0} the record of GrocMan it is; an import never changes a record it has not created. */
    RECOGNISED(ImportMessageLevel.INFO),
    /** As {@link #RECOGNISED}: {0} the product of GrocMan, {1} its stock unit, {2} the one in the source. */
    RECOGNISED_OTHER_UNIT(ImportMessageLevel.INFO),
    /**
     * In place of {@link #RECOGNISED} and {@link #RECOGNISED_OTHER_UNIT} in a preview, once per kind: {0} number of
     * records of GrocMan.
     */
    RECOGNISED_COUNT(ImportMessageLevel.INFO),
    /** {0} number of records of GrocMan whose record in the source is gone. */
    GONE_IN_SOURCE(ImportMessageLevel.INFO),
    /** {0} name of the record it was one with until now, {1} its own. */
    SEPARATED(ImportMessageLevel.WARNING),
    /**
     * {0} the record of GrocMan it is too, {1} number of the one in the source that is this record as well, {2} what
     * that one is called there now.
     */
    SHARED_WITH_RENAMED(ImportMessageLevel.WARNING),
    /** {0} number of the row in the source the product was imported from and that is gone, {1} that of the new one. */
    PRODUCT_OF_GONE_ROW(ImportMessageLevel.WARNING),
    /** The source repeated the key in a text of this record. */
    KEY_IN_TEXT(ImportMessageLevel.WARNING),
    /** {0} longest name. */
    NAME_TOO_LONG(ImportMessageLevel.WARNING),
    NAME_NOT_USABLE(ImportMessageLevel.WARNING),
    /** {0} the name, which another record of GrocMan has. */
    NAME_TAKEN(ImportMessageLevel.WARNING),
    /** {0} name and {1} number in the source of the one that keeps the name, {2} the name this one gets. */
    NAME_NUMBERED(ImportMessageLevel.INFO),
    /** {0} the name, which a product of GrocMan has that the import does not change, {1} the name this one gets. */
    NAME_NUMBERED_BESIDE_OTHER(ImportMessageLevel.INFO),
    PLURAL_NOT_USABLE(ImportMessageLevel.WARNING),
    /** {0} longest description. */
    DESCRIPTION_SHORTENED(ImportMessageLevel.WARNING),
    DESCRIPTION_CHARACTERS_REMOVED(ImportMessageLevel.WARNING),
    /** {0} number of the unit in the source. */
    CONVERSION_UNIT_MISSING(ImportMessageLevel.WARNING),
    CONVERSION_SAME_UNIT(ImportMessageLevel.WARNING),
    CONVERSION_FACTOR_NOT_USABLE(ImportMessageLevel.WARNING),
    /** {0} factor in the source, {1} factor taken over. */
    CONVERSION_ROUNDED(ImportMessageLevel.WARNING),
    /** {0} factor of the source, which is left out, {1} factor of GrocMan, both for the units {2} and {3}. */
    CONVERSION_KEPT(ImportMessageLevel.WARNING),
    /** {0} another factor of the source for the same units, {1} the one taken. */
    CONVERSION_CONTRADICTORY(ImportMessageLevel.WARNING),
    /** {0} factor of the opposite direction in the source, {1} the one taken. */
    CONVERSION_OPPOSITE_CONTRADICTORY(ImportMessageLevel.WARNING),
    /**
     * Of a unit called otherwise in the source than the one of GrocMan it is: {0} its factor, {1} the one taken, {2}
     * the conversion of the source that one is from.
     */
    CONVERSION_OF_RENAMED_UNIT(ImportMessageLevel.WARNING),
    CONVERSION_NOT_CONFIRMED(ImportMessageLevel.INFO),
    /** {0} number of the product in the source. */
    CONVERSIONS_WITHOUT_PRODUCT(ImportMessageLevel.WARNING),
    /** {0} number of the unit in the source, 0 when the product names none. */
    STOCK_UNIT_MISSING(ImportMessageLevel.WARNING),
    /** {0} the unit. */
    STOCK_UNIT_INACTIVE(ImportMessageLevel.WARNING),
    /** {0} label of the {@link ProductField}, {1} number of the record in the source. */
    REFERENCE_MISSING(ImportMessageLevel.WARNING),
    /** {0} label of the {@link ProductField}, {1} the record. */
    REFERENCE_INACTIVE(ImportMessageLevel.WARNING),
    /** {0} number of the parent in the source. */
    PARENT_MISSING(ImportMessageLevel.WARNING),
    /** {0} the parent it was to have, {1} the one it keeps: GrocMan refused a change of the first one. */
    PARENT_KEPT(ImportMessageLevel.WARNING),
    /** {0} the parent in the source, {1} the topmost one above it, which is taken. */
    PARENT_FLATTENED(ImportMessageLevel.WARNING),
    PARENT_CIRCLE(ImportMessageLevel.WARNING),
    /** Products of GrocMan that the import does not change are its children. */
    PARENT_HAS_CHILDREN(ImportMessageLevel.WARNING),
    /** {0} label of the {@link ProductField}, {1} what the source has; what GrocMan has stays. */
    VALUE_NOT_USABLE(ImportMessageLevel.WARNING),
    /** {0} column of the source, {1} what it has there, which it cannot mean; what GrocMan has stays. */
    VALUE_NOT_READABLE(ImportMessageLevel.WARNING),
    /** The row is left out: {0} column of the source, {1} what it has there, without which nobody knows what it is. */
    ROW_NOT_READABLE(ImportMessageLevel.WARNING),
    /** {0} label of the {@link ProductField}: never expires, which GrocMan knows only for the product as a whole. */
    DAYS_NEVER_NOT_POSSIBLE(ImportMessageLevel.WARNING),
    /** {0} the tare in the source, {1} the stock unit it is in there. */
    TARE_WITHOUT_WAY(ImportMessageLevel.WARNING),
    /** Too large or too small for GrocMan: {0} and {1} as for {@link #TARE_WITHOUT_WAY}. */
    TARE_OUT_OF_RANGE(ImportMessageLevel.WARNING),
    /** The user deleted the gram: {0} and {1} as for {@link #TARE_WITHOUT_WAY}. */
    TARE_WITHOUT_GRAM(ImportMessageLevel.WARNING),
    /** {0} label of the {@link ProductField}, {1} what the source has, {2} what is taken. */
    AMOUNT_ROUNDED(ImportMessageLevel.WARNING),
    NEVER_EXPIRES_NOT_POSSIBLE(ImportMessageLevel.WARNING),
    MIN_STOCK_NOT_TRACKED(ImportMessageLevel.WARNING),
    NUTRITION_KEPT(ImportMessageLevel.WARNING),
    /** {0} the purchase unit, {1} the stock unit. */
    NO_WAY_FROM_PURCHASE_UNIT(ImportMessageLevel.WARNING),
    /** Only in a preview: {0} the present stock unit, {1} the one in the source. The rules are asked at the run. */
    STOCK_UNIT_CHANGE_NOT_CHECKED(ImportMessageLevel.WARNING),
    /** {0} label of the {@link ProductField}, {1} the rule. */
    PRODUCT_REFUSED(ImportMessageLevel.WARNING),
    /** {0} number of products. */
    OPENED_COUNTS_AS_MISSING(ImportMessageLevel.INFO),
    /** {0} what the source calls the unit now, {1} what it is in GrocMan, {2} number of products that use it. */
    UNIT_CALLED_OTHERWISE(ImportMessageLevel.WARNING),
    /** {0} label of the {@link DroppedField}, {1} number of products. */
    FIELD_DROPPED(ImportMessageLevel.INFO),
    /** {0} number of the product in the source, {1} number of its barcodes. */
    BARCODES_WITHOUT_PRODUCT(ImportMessageLevel.WARNING),
    /** No import created the product, so it gets nothing: {0} number of its barcodes left out. */
    BARCODES_OF_OTHER_PRODUCT(ImportMessageLevel.INFO),
    /** {0} the rule. */
    BARCODE_NOT_USABLE(ImportMessageLevel.WARNING),
    /** The same for GrocMan as {0} a barcode of the source with {1} its number and {2} its product. */
    BARCODE_REPEATED(ImportMessageLevel.WARNING),
    /** {0} the product of GrocMan that has it. */
    BARCODE_TAKEN(ImportMessageLevel.WARNING),
    /**
     * {0} content of the source in {1} its unit; one {2} (unit of the package) of the product holds {3} of that unit.
     */
    BARCODE_CONTENT_DIFFERS(ImportMessageLevel.WARNING),
    /** In place of {@link #BARCODE_CONTENT_DIFFERS} in a preview: {0} number of barcodes. */
    BARCODE_CONTENT_DIFFERS_COUNT(ImportMessageLevel.WARNING),
    /** It has none: {0} the amount in the source, in the stock unit of the product, which cannot be told there. */
    BARCODE_CONTENT_WITHOUT_UNIT(ImportMessageLevel.WARNING),
    /** The source states none that can be taken over, GrocMan has one: {0} number of barcodes. */
    BARCODE_CONTENTS_KEPT(ImportMessageLevel.INFO),
    /** The content is kept: {0} its unit, {1} stock unit of the product; nothing leads from one to the other. */
    BARCODE_UNIT_NOT_CONVERTIBLE(ImportMessageLevel.WARNING),
    /** {0} number of barcodes. */
    BARCODE_PRICES_LEFT_OUT(ImportMessageLevel.INFO),
    /** {0} label of the {@link BarcodeField}, {1} the rule. */
    BARCODE_REFUSED(ImportMessageLevel.WARNING),
    /** {0} longest note. */
    NOTE_SHORTENED(ImportMessageLevel.WARNING),
    NOTE_CHARACTERS_REMOVED(ImportMessageLevel.WARNING),
    PICTURES_WITHOUT_PRODUCTS(ImportMessageLevel.WARNING),
    /** {0} number of pictures. */
    PICTURES_OF_MISSING_PRODUCTS(ImportMessageLevel.WARNING),
    /** No import created the products: {0} number of pictures. */
    PICTURES_OF_OTHER_PRODUCTS(ImportMessageLevel.INFO),
    /** Only in a preview. */
    PICTURES_CHECKED_LATER(ImportMessageLevel.INFO),
    PICTURE_OF_USER(ImportMessageLevel.INFO),
    PICTURE_NOT_FOUND(ImportMessageLevel.WARNING),
    PICTURE_EMPTY(ImportMessageLevel.WARNING),
    /** No answer came: {0} label of the {@link GrocyConnectionStatus}. */
    PICTURE_NOT_READ(ImportMessageLevel.WARNING),
    /** No complete answer came in time, and an earlier run could not fetch it either. */
    PICTURE_NOT_IN_TIME_AGAIN(ImportMessageLevel.WARNING),
    /** The source answered with something else: {0} the HTTP status. */
    PICTURE_NOT_DELIVERED(ImportMessageLevel.WARNING),
    /** {0} number of pictures without an answer in time, {1} number of those not asked for after them. */
    PICTURES_NOT_FETCHED(ImportMessageLevel.WARNING),
    /** {0} largest size in MiB. */
    PICTURE_TOO_LARGE(ImportMessageLevel.WARNING),
    /** {0} the rule. */
    PICTURE_REFUSED(ImportMessageLevel.WARNING),
    PICTURE_NOT_DECODED_IN_TIME(ImportMessageLevel.WARNING),
    PICTURE_PRODUCT_CHANGED(ImportMessageLevel.WARNING),
    /** Stock of the product has a due date in the source. */
    NEVER_EXPIRES_BUT_DATED(ImportMessageLevel.INFO),
    /** Only stock in GrocMan has one: when it is gone, the next import follows the source. */
    NEVER_EXPIRES_BUT_DATED_HERE(ImportMessageLevel.INFO),
    /** No product was imported yet: {0} number of rows left out. */
    STOCK_WITHOUT_PRODUCTS(ImportMessageLevel.WARNING),
    /** The record is the product: {0} number of rows left out. */
    STOCK_PRODUCT_NOT_IMPORTED(ImportMessageLevel.WARNING),
    /** The record is the product: {0} number of rows left out. */
    STOCK_PRODUCT_NOT_TRACKED(ImportMessageLevel.WARNING),
    /** Its stock unit in the source is not in GrocMan or cannot be told: {0} number of rows. */
    STOCK_UNIT_NOT_IMPORTED(ImportMessageLevel.WARNING),
    /** The record is the product: {0} its unit in the source, {1} its stock unit, {2} number of rows left out. */
    STOCK_NOT_CONVERTIBLE(ImportMessageLevel.WARNING),
    /** Only a preview: {0} number of rows whose amount converts only with what this import would create. */
    STOCK_WAY_PLANNED(ImportMessageLevel.INFO),
    /** The source does not name a product in a way that can be read. */
    STOCK_PRODUCT_NOT_READABLE(ImportMessageLevel.WARNING),
    /** {0} what the source has in place of an amount. */
    STOCK_AMOUNT_NOT_READABLE(ImportMessageLevel.WARNING),
    /** It has none. */
    STOCK_AMOUNT_ABSENT(ImportMessageLevel.WARNING),
    /** Below 0 without saying of which stock: {0} amount and {1} unit in the source. */
    STOCK_NEGATIVE_OF_UNKNOWN(ImportMessageLevel.WARNING),
    /** A value of the same stock is missing or cannot be read: {0} amount and {1} unit in the source. */
    STOCK_UNSURE(ImportMessageLevel.WARNING),
    /** {0} amount and {1} unit in the source. */
    STOCK_AMOUNT_NOT_USABLE(ImportMessageLevel.WARNING),
    /** {0} amount in the source, {1} amount taken. */
    STOCK_AMOUNT_ROUNDED(ImportMessageLevel.WARNING),
    /** {0} number of rows whose amount is rounded to 0. */
    STOCK_AMOUNT_TOO_SMALL(ImportMessageLevel.INFO),
    /**
     * The source contradicts itself: {0} the location, {1} what it has there, {2} what it takes from that (below 0),
     * {3} the unit, {4} the amount imported there.
     */
    STOCK_NEGATIVE(ImportMessageLevel.WARNING),
    /** As {@link #STOCK_NEGATIVE}, but below 0 elsewhere: {0} location, {1} its amount, {2} unit, {3} imported. */
    STOCK_NEGATIVE_ELSEWHERE(ImportMessageLevel.WARNING),
    /** The same where no usable location is named: {0} present, {1} missing, {2} unit, {3} imported. */
    STOCK_NEGATIVE_NOWHERE(ImportMessageLevel.WARNING),
    /** In place of these two in a preview: {0} number of products and locations. */
    STOCK_NEGATIVE_COUNT(ImportMessageLevel.WARNING),
    /** {0} the date in the source; the product never expires in GrocMan. */
    STOCK_DUE_DATE_DROPPED(ImportMessageLevel.WARNING),
    /** A new entry goes without: {0} label of the value, {1} what the source has. */
    STOCK_VALUE_NOT_USABLE(ImportMessageLevel.WARNING),
    /** The same where the source has nothing: {0} label of the value. */
    STOCK_VALUE_ABSENT(ImportMessageLevel.WARNING),
    /** An entry keeps what it has: {0} label of the value, {1} what the source has. */
    STOCK_VALUE_KEPT(ImportMessageLevel.WARNING),
    /** The same where the source has nothing: {0} label of the value. */
    STOCK_VALUE_KEPT_ABSENT(ImportMessageLevel.WARNING),
    /** A new entry counts as unopened, because the source says nothing. */
    STOCK_OPENED_ABSENT(ImportMessageLevel.WARNING),
    /** A new entry counts as unopened: {0} what the source has. */
    STOCK_OPENED_NOT_READABLE(ImportMessageLevel.WARNING),
    /** {0} number of the location in the source, {1} the default location of the product, which is taken. */
    STOCK_LOCATION_REPLACED(ImportMessageLevel.WARNING),
    /** The source names no location: {0} the default location of the product, which is taken. */
    STOCK_LOCATION_DEFAULT(ImportMessageLevel.WARNING),
    /** GrocMan has no active location: {0} number of rows left out. */
    STOCK_WITHOUT_LOCATION(ImportMessageLevel.WARNING),
    /** {0} number of rows in a freezer whose product is not meant for one. */
    STOCK_NOT_FREEZABLE(ImportMessageLevel.INFO),
    /** {0} number of rows with the price 0, which means that nobody knows it. */
    STOCK_PRICE_ZERO(ImportMessageLevel.INFO),
    /** {0} number of rows whose store is gone. */
    STOCK_STORE_MISSING(ImportMessageLevel.INFO),
    /** {0} longest note. */
    STOCK_NOTE_SHORTENED(ImportMessageLevel.WARNING),
    STOCK_NOTE_CHARACTERS_REMOVED(ImportMessageLevel.WARNING),
    /** The source repeated the key in the note. */
    STOCK_NOTE_HOLDS_KEY(ImportMessageLevel.WARNING),
    /** {0} number of entries whose note is another one in the source. */
    STOCK_NOTE_DIFFERS(ImportMessageLevel.INFO),
    /** Something was booked on it in GrocMan: {0} amount and {1} unit there, {2} amount and {3} unit in the source. */
    STOCK_KEPT(ImportMessageLevel.INFO),
    /** As {@link #STOCK_KEPT}, but the source no longer has it: {0} amount and {1} unit in GrocMan. */
    STOCK_KEPT_GONE(ImportMessageLevel.INFO),
    /** As {@link #STOCK_KEPT}, but the amount in the source has changed since the last import. */
    STOCK_KEPT_CHANGED(ImportMessageLevel.WARNING),
    /** As {@link #STOCK_KEPT_GONE}, but the source has new stock of the product, which can be the same. */
    STOCK_KEPT_REPLACED(ImportMessageLevel.WARNING),
    /** {0} number of entries booked on in GrocMan of which both have the same amount. */
    STOCK_KEPT_EQUAL(ImportMessageLevel.INFO),
    /** Booked on in GrocMan, and its row is of another product now: {0} amount, {1} unit, {2} that product. */
    STOCK_KEPT_OTHER_PRODUCT(ImportMessageLevel.WARNING),
    /** Entries are not to be changed, and its row is of another product now: {0} amount, {1} unit, {2} that product. */
    STOCK_LEFT_OTHER_PRODUCT(ImportMessageLevel.WARNING),
    /**
     * About a product: {0} number of entries that are kept although their rows are gone, because nobody knows for
     * certain how much of it the source has; the messages about its rows say why.
     */
    STOCK_KEPT_UNSURE(ImportMessageLevel.WARNING),
    /** It stays, but the source has set its row off against an amount below 0: {0} amount and {1} unit in GrocMan. */
    STOCK_KEPT_SET_OFF(ImportMessageLevel.WARNING),
    /** Entries are not to be changed, the source no longer has this one but new stock: {0} amount, {1} unit. */
    STOCK_LEFT_REPLACED(ImportMessageLevel.WARNING),
    /** {0} number of entries, {1} their value, {2} the currency. */
    STOCK_CREATED(ImportMessageLevel.INFO),
    /** {0} number of entries, {1} what they are worth more than before, {2} the currency. */
    STOCK_CHANGED(ImportMessageLevel.INFO),
    /** The source no longer has them: {0} number of entries, {1} their value, {2} the currency. */
    STOCK_CLOSED(ImportMessageLevel.INFO),
    /** Before the first import: {0} number of products that are in stock in GrocMan already. */
    STOCK_THERE_ALREADY(ImportMessageLevel.WARNING),
    /** The shipped key "initial stock" cannot be chosen any more. */
    STOCK_WITHOUT_KEY(ImportMessageLevel.INFO),
    /** {0} label of the question. */
    ANSWER_MISSING(ImportMessageLevel.ERROR),
    /** {0} label of the question, {1} the answer. */
    ANSWER_NOT_USABLE(ImportMessageLevel.ERROR),
    /** {0} the abbreviation. */
    ANSWER_ABBREVIATION_TAKEN(ImportMessageLevel.ERROR),
    /** {0} label of the {@link GrocyConnectionStatus}. */
    SOURCE_NOT_READ(ImportMessageLevel.ERROR),
    /** While a stage saved every record by itself: {0} label of the {@link GrocyConnectionStatus}. */
    SOURCE_LOST(ImportMessageLevel.ERROR),
    RUN_INTERRUPTED(ImportMessageLevel.WARNING),
    /** During a stage that saves every record by itself. */
    RUN_INTERRUPTED_PARTLY_SAVED(ImportMessageLevel.WARNING),
    /** No stage was under way. */
    RUN_INTERRUPTED_BETWEEN_STAGES(ImportMessageLevel.WARNING),
    CHANGED_MEANWHILE(ImportMessageLevel.ERROR),
    UNEXPECTED_FAILURE(ImportMessageLevel.ERROR),
    /** During a stage that saves every record by itself. */
    UNEXPECTED_FAILURE_PARTLY_SAVED(ImportMessageLevel.ERROR);

    private final ImportMessageLevel level;

    ImportMessageCode(ImportMessageLevel level) {
        this.level = level;
    }

    ImportMessageLevel level() {
        return level;
    }
}
