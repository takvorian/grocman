package de.tiktak.grocman.common.error;

/**
 * All stable error codes of the API (API-C-5), in one place.
 *
 * <p>Error codes ({@code code} of a problem response) have the text key {@code server.error.<CODE>}. Field codes
 * ({@code errors[].code}, constants starting with {@code FIELD_}) have the text key {@code server.validation.<CODE>};
 * field codes of bean-validation constraints are derived from the annotation by {@link #constraintCode(String)}
 * ({@code @NotBlank} → {@code NOT_BLANK}). Tests check that every constant here and every constraint annotation used in
 * the main code has an English and a German text. Modules add their codes here.
 */
public final class ErrorCodes {

    /** 400: one or more fields are invalid; details in {@code errors}. */
    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    /** 400: the request cannot be read (malformed JSON, missing header, unsupported header value). */
    public static final String MALFORMED_REQUEST = "MALFORMED_REQUEST";
    /** Any other 4xx status without a more specific code (e.g. 414, 431). */
    public static final String REQUEST_REJECTED = "REQUEST_REJECTED";
    /** 413: the request body is too large. */
    public static final String PAYLOAD_TOO_LARGE = "PAYLOAD_TOO_LARGE";
    /** 404: unknown route or resource. */
    public static final String NOT_FOUND = "NOT_FOUND";
    /** 405: the route exists, the HTTP method does not. */
    public static final String METHOD_NOT_ALLOWED = "METHOD_NOT_ALLOWED";
    /** 406/415: request or response media type not supported. */
    public static final String MEDIA_TYPE_NOT_SUPPORTED = "MEDIA_TYPE_NOT_SUPPORTED";
    /** 409: the record was changed by someone else since the client read it (Q-NF-2). */
    public static final String CONCURRENT_MODIFICATION = "CONCURRENT_MODIFICATION";
    /** 409: a database constraint (uniqueness, foreign key) rejected the change. */
    public static final String CONSTRAINT_VIOLATION = "CONSTRAINT_VIOLATION";
    /** 409: the name is already used, ignoring case and accents ({@code common.text.UniqueNames}). */
    public static final String NAME_NOT_UNIQUE = "NAME_NOT_UNIQUE";
    /** 401: the request needs a signed-in user (API-C-5, Q-SEC-1). */
    public static final String UNAUTHENTICATED = "UNAUTHENTICATED";
    /** 403: the signed-in user lacks the permission the endpoint requires (Q-SEC-5, Q-SEC-7). */
    public static final String FORBIDDEN = "FORBIDDEN";
    /** 403: the CSRF token of a state-changing request is missing or wrong (Q-SEC-2). */
    public static final String CSRF_TOKEN_INVALID = "CSRF_TOKEN_INVALID";
    /** 403: the user must change the initial password before doing anything else (W01.3, Q-SEC-8). */
    public static final String PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED";
    /** 401: user name or password wrong, user inactive or without password; deliberately one code (W01.2). */
    public static final String INVALID_CREDENTIALS = "INVALID_CREDENTIALS";
    /** 429: sign-in locked after too many failed attempts; {@code Retry-After} says for how long (Q-SEC-4). */
    public static final String LOGIN_LOCKED = "LOGIN_LOCKED";
    /**
     * 403: the endpoint needs a web session; a personal access token cannot call it (Q-SEC-3: no tokens from tokens).
     */
    public static final String SESSION_REQUIRED = "SESSION_REQUIRED";
    /** 401: the pairing code is unknown, used, expired or its user inactive; deliberately one code (A01.1). */
    public static final String PAIRING_CODE_INVALID = "PAIRING_CODE_INVALID";
    /** 422: the change would leave no active administrator who can sign in with a password (W24.4). */
    public static final String LAST_ADMINISTRATOR = "LAST_ADMINISTRATOR";
    /** 422: the administrator role always has every permission and cannot be changed (Q-SEC-6). */
    public static final String ROLE_NOT_EDITABLE = "ROLE_NOT_EDITABLE";
    /** 422: shipped roles cannot be deleted (Q-SEC-6). */
    public static final String ROLE_NOT_DELETABLE = "ROLE_NOT_DELETABLE";
    /** 409: the role is still held by {0} users (W24.3). */
    public static final String ROLE_IN_USE = "ROLE_IN_USE";
    /** 500: unexpected error; details only in the server log. */
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    /** 404: the language does not exist (maintenance) or is not active (delivery of texts, Q-I18N-3). */
    public static final String LANGUAGE_NOT_FOUND = "LANGUAGE_NOT_FOUND";
    /** 409: a language with this code exists already (W25.3). */
    public static final String LANGUAGE_EXISTS = "LANGUAGE_EXISTS";
    /** 422: English is the fallback language (Q-I18N-5): it can be neither deleted nor deactivated. */
    public static final String LANGUAGE_FALLBACK_REQUIRED = "LANGUAGE_FALLBACK_REQUIRED";
    /** 422: the default language stays active and cannot be deleted or unset; make another language default first. */
    public static final String LANGUAGE_DEFAULT_REQUIRED = "LANGUAGE_DEFAULT_REQUIRED";
    /** 422: a shipped language cannot be deleted (the next start would bring it back); deactivate it instead. */
    public static final String LANGUAGE_SHIPPED = "LANGUAGE_SHIPPED";

    // --- keys (FM-K, FM-BK-4, W22) ---
    /** 409: one of the booking types already belongs to another key type (FM-BK-4, W22.3). */
    public static final String BOOKING_TYPE_ALREADY_ASSIGNED = "BOOKING_TYPE_ALREADY_ASSIGNED";
    /** 422: shipped system key types can be renamed but not deleted (FM-K-2, W22.3). */
    public static final String SYSTEM_KEY_TYPE_NOT_DELETABLE = "SYSTEM_KEY_TYPE_NOT_DELETABLE";
    /** 409: the key type cannot be deleted while one of its keys is used (FM-K-3). */
    public static final String KEY_TYPE_IN_USE = "KEY_TYPE_IN_USE";
    /** 409: the key is used by bookings or products: deactivate it instead (FM-K-3). */
    public static final String KEY_IN_USE = "KEY_IN_USE";
    /**
     * 409: a new order sent as complete list does not name exactly the current records (one was added or deleted
     * meanwhile); the client reloads. For every order list but the key module's, which has {@link #KEY_ORDER_MISMATCH}.
     */
    public static final String ORDER_MISMATCH = "ORDER_MISMATCH";
    /** 409: the new order does not list exactly the current keys of the key type (W22.2). */
    public static final String KEY_ORDER_MISMATCH = "KEY_ORDER_MISMATCH";
    /** 422: a required key type needs an active key, otherwise no booking of its types is possible (FM-BK-4). */
    public static final String REQUIRED_KEY_TYPE_WITHOUT_ACTIVE_KEY = "REQUIRED_KEY_TYPE_WITHOUT_ACTIVE_KEY";
    /** 422: the last active key of a required key type cannot be deactivated or deleted (FM-BK-4). */
    public static final String LAST_ACTIVE_KEY_OF_REQUIRED_TYPE = "LAST_ACTIVE_KEY_OF_REQUIRED_TYPE";

    /** Field: a value is required. */
    public static final String FIELD_REQUIRED = "REQUIRED";
    /** Field: the value has the wrong type or format. */
    public static final String FIELD_INVALID = "INVALID";
    /** Field: the request contains a property the endpoint does not know. */
    public static final String FIELD_UNKNOWN_PROPERTY = "UNKNOWN_PROPERTY";
    /** Field: a changing request has a query parameter the endpoint does not know. */
    public static final String FIELD_UNKNOWN_PARAMETER = "UNKNOWN_PARAMETER";
    /** Field: the value is below the minimum {0}. */
    public static final String FIELD_MIN = "MIN";
    /** Field: the value is above the maximum {0}. */
    public static final String FIELD_MAX = "MAX";
    /** Field: the list cannot be sorted by field {0}. */
    public static final String FIELD_NOT_SORTABLE = "NOT_SORTABLE";

    /**
     * Field: this entry was changed by someone else since the client read it; named in the {@code errors} of the 409
     * {@link #CONCURRENT_MODIFICATION} of a request that changes several records at once ({@code PUT /settings}).
     */
    public static final String FIELD_CONCURRENT_MODIFICATION = CONCURRENT_MODIFICATION;
    /** Field: the name contains a control, invisible, private-use or unassigned character ({@code UniqueNames}). */
    public static final String FIELD_NAME_INVALID_CHARACTER = "NAME_INVALID_CHARACTER";
    /**
     * Field: the name is already used, ignoring case and accents; named in the {@code errors} of the 409
     * {@link #NAME_NOT_UNIQUE}, with the same code.
     */
    public static final String FIELD_NAME_NOT_UNIQUE = NAME_NOT_UNIQUE;
    /** Field: the name is too long for its column or its comparison key ({@code UniqueNames}). */
    public static final String FIELD_NAME_TOO_LONG = "NAME_TOO_LONG";
    /**
     * Field: the user name breaks the rules: {0} to {1} characters, letters that reduce to a-z (ä, é: yes; ø, ł,
     * Cyrillic: no), digits and . _ - @.
     */
    public static final String FIELD_USERNAME_INVALID = "USERNAME_INVALID";
    /** Field: the current password is wrong (counts as a failed sign-in, Q-SEC-4). */
    public static final String FIELD_WRONG_PASSWORD = "WRONG_PASSWORD";
    /** Field: the new password is shorter than {0} characters. */
    public static final String FIELD_PASSWORD_TOO_SHORT = "PASSWORD_TOO_SHORT";
    /** Field: the new password is longer than {0} bytes in UTF-8 (BCrypt ignores the rest). */
    public static final String FIELD_PASSWORD_TOO_LONG = "PASSWORD_TOO_LONG";
    /** Field: the new password equals the user name. */
    public static final String FIELD_PASSWORD_EQUALS_USERNAME = "PASSWORD_EQUALS_USERNAME";
    /** Field: the new password equals the current one. */
    public static final String FIELD_PASSWORD_UNCHANGED = "PASSWORD_UNCHANGED";
    /** Field: the point in time must lie in the future (e.g. the expiry of an access token). */
    public static final String FIELD_NOT_IN_FUTURE = "NOT_IN_FUTURE";
    /** Field: the language is not one of the languages texts exist in. */
    public static final String FIELD_LANGUAGE_NOT_SUPPORTED = "LANGUAGE_NOT_SUPPORTED";

    /** Field: a language with this code exists already; in the {@code errors} of the 409 {@link #LANGUAGE_EXISTS}. */
    public static final String FIELD_LANGUAGE_EXISTS = LANGUAGE_EXISTS;
    /** Field: not a language code with optional region such as {@code de} or {@code pt-BR} (W25.3). */
    public static final String FIELD_LANGUAGE_CODE_INVALID = "LANGUAGE_CODE_INVALID";
    /** Field: no language has this code. */
    public static final String FIELD_LANGUAGE_UNKNOWN = "LANGUAGE_UNKNOWN";
    /** Field: no text has this key. */
    public static final String FIELD_TEXT_KEY_UNKNOWN = "TEXT_KEY_UNKNOWN";
    /** Field: the same key and language occur twice in one request or file. */
    public static final String FIELD_TEXT_DUPLICATE = "TEXT_DUPLICATE";
    /** Field: the text must have exactly the placeholders {0} of the English text (Q-I18N-5). */
    public static final String FIELD_PLACEHOLDER_MISMATCH = "PLACEHOLDER_MISMATCH";
    /** Field: the English text has no placeholders, so this one must not have any either (Q-I18N-5). */
    public static final String FIELD_PLACEHOLDERS_NOT_ALLOWED = "PLACEHOLDERS_NOT_ALLOWED";
    /** Field: a curly brace that is not part of a placeholder {@code {0}} ({@code i18n.domain.TextPattern}). */
    public static final String FIELD_TEXT_PATTERN_INVALID = "TEXT_PATTERN_INVALID";
    /** Field: the text is longer than {0} characters. */
    public static final String FIELD_TEXT_TOO_LONG = "TEXT_TOO_LONG";
    /** Field: the imported file is not UTF-8 or not valid properties or JSON of the expected shape (W25.4). */
    public static final String FIELD_IMPORT_UNREADABLE = "IMPORT_UNREADABLE";

    // --- keys (FM-K, W22) ---
    /** Field: an inactive key cannot be the default of its key type (FM-K-3). */
    public static final String FIELD_DEFAULT_KEY_INACTIVE = "DEFAULT_KEY_INACTIVE";
    /** Field: key types for products have no booking types and are never required (FM-K-4). */
    public static final String FIELD_NOT_FOR_PRODUCT_KEYS = "NOT_FOR_PRODUCT_KEYS";
    /** Field: the list names the same value more than once. */
    public static final String FIELD_DUPLICATE = "DUPLICATE";

    // --- settings (FM-SET) ---------------------------------------------------------------------------------------
    /** 422: the user has already stored the maximum number {0} of remembered views. */
    public static final String VIEW_STATE_LIMIT_REACHED = "VIEW_STATE_LIMIT_REACHED";
    /** Field: no setting with this key exists (for this scope). */
    public static final String FIELD_SETTING_UNKNOWN = "SETTING_UNKNOWN";
    /** Field: the setting occurs more than once in the request. */
    public static final String FIELD_SETTING_DUPLICATE = "SETTING_DUPLICATE";
    /** Field: the text contains NUL or an incomplete character (same text as {@code @StorableText}). */
    public static final String FIELD_TEXT_NOT_STORABLE = "STORABLE_TEXT";
    /** Field: the number has more than {0} digits after the decimal point. */
    public static final String FIELD_TOO_MANY_DECIMALS = "TOO_MANY_DECIMALS";
    /** Field: the value is not one of the allowed values. */
    public static final String FIELD_VALUE_NOT_ALLOWED = "VALUE_NOT_ALLOWED";
    /** Field: not a time of day {@code HH:MM}. */
    public static final String FIELD_TIME_OF_DAY_INVALID = "TIME_OF_DAY_INVALID";
    /** Field: not a known region time zone such as {@code Europe/Berlin}. */
    public static final String FIELD_TIME_ZONE_INVALID = "TIME_ZONE_INVALID";
    /** Field: not an ISO 4217 currency code such as {@code EUR}. */
    public static final String FIELD_CURRENCY_INVALID = "CURRENCY_INVALID";
    /** Field: the view key breaks the pattern {0}. */
    public static final String FIELD_VIEW_KEY_INVALID = "VIEW_KEY_INVALID";
    /** Field: the remembered view state is not a JSON object. */
    public static final String FIELD_VIEW_STATE_NOT_OBJECT = "VIEW_STATE_NOT_OBJECT";
    /** Field: the remembered view state is longer than {0} characters. */
    public static final String FIELD_VIEW_STATE_TOO_LARGE = "VIEW_STATE_TOO_LARGE";

    // --- files (E6, API-C-10) --------------------------------------------------------------------------------------
    /** Field: the uploaded file is empty. */
    public static final String FIELD_FILE_EMPTY = "FILE_EMPTY";
    /** Field: the content of the file is not one of the allowed types {0}. */
    public static final String FIELD_FILE_TYPE_NOT_ALLOWED = "FILE_TYPE_NOT_ALLOWED";

    // --- units, conversions, container types (FM-U, FM-CT, W07, W08.4) ---------------------------------------------
    /** 409: the abbreviation is already used by another unit, ignoring case and accents. */
    public static final String ABBREVIATION_NOT_UNIQUE = "ABBREVIATION_NOT_UNIQUE";
    /** Field: another unit has this abbreviation; in the {@code errors} of the 409 {@link #ABBREVIATION_NOT_UNIQUE}. */
    public static final String FIELD_ABBREVIATION_NOT_UNIQUE = ABBREVIATION_NOT_UNIQUE;
    /** 409: the unit is used (conversions, container types, products, stock …): deactivate it instead. */
    public static final String UNIT_IN_USE = "UNIT_IN_USE";
    /** 409: this scope already has a conversion between the two units, in one direction or the other (FM-U-1). */
    public static final String CONVERSION_EXISTS = "CONVERSION_EXISTS";
    /** 422: the conversion of a barcode follows from its content and is changed only there (FM-P-4). */
    public static final String BARCODE_CONVERSION_READ_ONLY = "BARCODE_CONVERSION_READ_ONLY";
    /**
     * 422, also field: no chain of conversions leads from unit {0} to unit {1} for product {2}, a dash without
     * product (FM-U-4).
     */
    public static final String CONVERSION_NOT_FOUND = "CONVERSION_NOT_FOUND";
    /** 422, also field: the amount converted from unit {0} to unit {1} is too large or too small to be stored. */
    public static final String CONVERSION_OUT_OF_RANGE = "CONVERSION_OUT_OF_RANGE";
    /** 409: the container type is used by stock entries or products: deactivate it instead (FM-CT-1). */
    public static final String CONTAINER_TYPE_IN_USE = "CONTAINER_TYPE_IN_USE";
    /** Field: no unit has this id or abbreviation (API-C-9). */
    public static final String FIELD_UNIT_UNKNOWN = "UNIT_UNKNOWN";
    /** Field: a conversion connects two different units. */
    public static final String FIELD_SAME_UNIT = "SAME_UNIT";
    /** Field: an abbreviation of digits only would be read as a unit id (API-C-9). */
    public static final String FIELD_ABBREVIATION_NUMERIC = "ABBREVIATION_NUMERIC";
    /** Field: a capacity needs both an amount and a unit. */
    public static final String FIELD_CAPACITY_INCOMPLETE = "CAPACITY_INCOMPLETE";

    // --- master data: locations, stores, product groups, states, actions (FM-L, FM-ST, W08-W10) ----------------
    /** 409: the location is used by stock or products: deactivate it instead (FM conventions, W08.3). */
    public static final String LOCATION_IN_USE = "LOCATION_IN_USE";
    /** 409: the store is used by products, stock, prices or receipts: deactivate it instead. */
    public static final String STORE_IN_USE = "STORE_IN_USE";
    /** 409: the product group is used by products: deactivate it instead (W10.2). */
    public static final String PRODUCT_GROUP_IN_USE = "PRODUCT_GROUP_IN_USE";
    /** 409: the state is used by stock, actions or transitions: deactivate it instead (FM-ST-1). */
    public static final String STATE_IN_USE = "STATE_IN_USE";
    /** 409: the action is used by transitions: deactivate it instead (FM-ST-1). */
    public static final String ACTION_IN_USE = "ACTION_IN_USE";
    /** 409: the product has stock, bookings, recipes, shopping items or children: deactivate it instead (FM-P-8). */
    public static final String PRODUCT_IN_USE = "PRODUCT_IN_USE";
    /** 404: no product has this barcode (FM-P-4, FM-P-5). */
    public static final String BARCODE_NOT_FOUND = "BARCODE_NOT_FOUND";
    /** 409: the barcode is already used, by another product or twice by this one (FM-P-4). */
    public static final String BARCODE_NOT_UNIQUE = "BARCODE_NOT_UNIQUE";
    /** Field: this barcode exists already; in the {@code errors} of the 409 {@link #BARCODE_NOT_UNIQUE}. */
    public static final String FIELD_BARCODE_NOT_UNIQUE = BARCODE_NOT_UNIQUE;
    /** Field: a barcode has 1 to {0} characters of printable ASCII, a letter or digit among them, no / \ ; %. */
    public static final String FIELD_BARCODE_INVALID = "BARCODE_INVALID";
    /** Field: the code is one of the labels GrocMan or Grocy prints (FM-QR-1, FM-QR-7), no barcode. */
    public static final String FIELD_BARCODE_IS_LABEL = "BARCODE_IS_LABEL";
    /** Field: no product has this barcode. */
    public static final String FIELD_BARCODE_UNKNOWN = "BARCODE_UNKNOWN";
    /** Field: the barcode belongs to another product than the one named beside it (FM-U-3). */
    public static final String FIELD_BARCODE_NOT_OF_PRODUCT = "BARCODE_NOT_OF_PRODUCT";
    /** Field: the code is not among the barcodes of the new product in the same request (FM-P-6). */
    public static final String FIELD_BARCODE_NOT_LISTED = "BARCODE_NOT_LISTED";
    /** Field: the content of a package needs both an amount and a unit (FM-P-4). */
    public static final String FIELD_CONTENT_INCOMPLETE = "CONTENT_INCOMPLETE";
    /** Field: a product cannot be its own parent (FM-P-2). */
    public static final String FIELD_PARENT_IS_SELF = "PARENT_IS_SELF";
    /** Field: the parent has a parent itself; there is only one level (FM-P-2). */
    public static final String FIELD_PARENT_IS_CHILD = "PARENT_IS_CHILD";
    /** Field: a product with children cannot get a parent; there is only one level (FM-P-2). */
    public static final String FIELD_PRODUCT_HAS_CHILDREN = "PRODUCT_HAS_CHILDREN";
    /** Field: the key belongs to a key type for bookings, not for products (FM-K-4). */
    public static final String FIELD_KEY_NOT_FOR_PRODUCTS = "KEY_NOT_FOR_PRODUCTS";
    /** Field: a minimum stock needs a product whose stock is tracked (FM-P-3). */
    public static final String FIELD_STOCK_NOT_TRACKED = "STOCK_NOT_TRACKED";
    /** Field: a product that never expires has no due date, which this value needs (FM-P, D35). */
    public static final String FIELD_NEVER_EXPIRES = "NEVER_EXPIRES";
    /** Field: no record with this id exists. */
    public static final String FIELD_UNKNOWN_ID = "UNKNOWN_ID";
    /** Field: a value is missing; the code of {@code @NotNull}, for values only the service can require. */
    public static final String FIELD_NOT_NULL = "NOT_NULL";
    /** Field: a single-line text contains a control, invisible, private-use or unassigned character. */
    public static final String FIELD_TEXT_INVALID_CHARACTER = "TEXT_INVALID_CHARACTER";
    /** Field: a text that is compared line by line (a receipt text, FM-L-4) contains a line break or tab. */
    public static final String FIELD_TEXT_NOT_SINGLE_LINE = "TEXT_NOT_SINGLE_LINE";
    /** Field: the referenced record is inactive and cannot be chosen any more. */
    public static final String FIELD_REFERENCE_INACTIVE = "REFERENCE_INACTIVE";
    /** Field: the picture cannot be read (damaged, or an unsupported variant of its format). */
    public static final String FIELD_IMAGE_UNREADABLE = "IMAGE_UNREADABLE";
    /** Field: the picture has more than {0} pixels on one side or more than {1} pixels in all. */
    public static final String FIELD_IMAGE_TOO_LARGE = "IMAGE_TOO_LARGE";
    /** Field: a JPEG with several scans (progressive) has too many pixels. */
    public static final String FIELD_IMAGE_TOO_COMPLEX = "IMAGE_TOO_COMPLEX";

    // --- M1-B6: labels (FM-QR, W27) ---------------------------------------------------------------------------------
    /** 404: the code is one of a label (GrocMan's or Grocy's) that names nothing known here (FM-QR-2, FM-QR-7). */
    public static final String LABEL_NOT_FOUND = "LABEL_NOT_FOUND";
    /** Field: the columns need {0} mm, the sheet is only {1} mm wide (FM-QR-5). */
    public static final String FIELD_LABELS_TOO_WIDE = "LABELS_TOO_WIDE";
    /** Field: the rows need {0} mm, the sheet is only {1} mm high (FM-QR-5). */
    public static final String FIELD_LABELS_TOO_HIGH = "LABELS_TOO_HIGH";
    /** Field: code, quiet zone and text need {0} mm, the label is only {1} mm wide (FM-QR-6). */
    public static final String FIELD_LABEL_TOO_NARROW = "LABEL_TOO_NARROW";
    /** Field: code, quiet zone and text need {0} mm, the label is only {1} mm high (FM-QR-6). */
    public static final String FIELD_LABEL_TOO_LOW = "LABEL_TOO_LOW";
    /** Field: one print has at most {0} labels (FM-QR-4). */
    public static final String FIELD_TOO_MANY_LABELS = "TOO_MANY_LABELS";
    /** Field: the print list holds at most {0} products (W27.6). */
    public static final String FIELD_PRINT_LIST_FULL = "PRINT_LIST_FULL";
    /** Field: a label text that is not saved can only be previewed, not printed (W04.8). */
    public static final String FIELD_LABEL_TEXT_UNSAVED = "LABEL_TEXT_UNSAVED";

    // M1-B4: state transitions, bulk editing, CSV of products.
    /** The product already has a transition for this action and from-state (FM-ST-1). */
    public static final String TRANSITION_EXISTS = "TRANSITION_EXISTS";
    /** Field: likewise, on the action or, when copying, on the product. */
    public static final String FIELD_TRANSITION_EXISTS = TRANSITION_EXISTS;
    /** Field: a transition leads to another state than the one it starts from (FM-ST-1). */
    public static final String FIELD_STATE_UNCHANGED = "STATE_UNCHANGED";
    /** Field: a transition that keeps the due date has no due days (FM-ST-1). */
    public static final String FIELD_DUE_DATE_KEPT = "DUE_DATE_KEPT";
    /** 422: the filter finds more than the {0} products a CSV file can have (W06.5). */
    public static final String EXPORT_TOO_LARGE = "EXPORT_TOO_LARGE";
    /** Field: the CSV file is not UTF-8 or has misplaced quotes (W06.5). */
    public static final String FIELD_CSV_UNREADABLE = "CSV_UNREADABLE";
    /** Field: the name of column number {0} of the CSV file is unknown. */
    public static final String FIELD_CSV_COLUMN_UNKNOWN = "CSV_COLUMN_UNKNOWN";
    /** Field: column number {0} of the CSV file is there already. */
    public static final String FIELD_CSV_COLUMN_TWICE = "CSV_COLUMN_TWICE";
    /** Field: the CSV file has neither the column {0} nor {1}. */
    public static final String FIELD_CSV_COLUMN_MISSING = "CSV_COLUMN_MISSING";
    /** Field: row {0} of the CSV file has more cells than there are columns. */
    public static final String FIELD_CSV_SURPLUS_CELL = "CSV_SURPLUS_CELL";
    /** Field: the CSV file has more than {0} rows. */
    public static final String FIELD_CSV_TOO_MANY_ROWS = "CSV_TOO_MANY_ROWS";
    /** Field: a cell of a CSV file is no number with the decimal mark {0}. */
    public static final String FIELD_CSV_NUMBER_FORMAT = "CSV_NUMBER_FORMAT";
    /** Field: no record has the name in a cell of a CSV file or in a request (API-SCRIPT-2). */
    public static final String FIELD_NAME_UNKNOWN = "NAME_UNKNOWN";
    /** Field: several records have the name in a cell of a CSV file or in a request (API-SCRIPT-2). */
    public static final String FIELD_NAME_AMBIGUOUS = "NAME_AMBIGUOUS";

    // --- barcode lookup (M1-B5: FM-BC, W23.3) ----------------------------------------------------------------------
    /** 422: a shipped barcode service cannot be deleted; deactivate it instead (FM-BC-6). */
    public static final String BARCODE_PROVIDER_NOT_DELETABLE = "BARCODE_PROVIDER_NOT_DELETABLE";
    /** 422: no active barcode service has data for this barcode that could be taken over (FM-P-9, D34). */
    public static final String LOOKUP_NOT_FOUND = "LOOKUP_NOT_FOUND";
    /** 422: the barcode service has no picture for this barcode (FM-P-9). */
    public static final String LOOKUP_WITHOUT_PICTURE = "LOOKUP_WITHOUT_PICTURE";
    /** 422: the picture could not be loaded from the barcode service, or its address is refused (FM-P-9). */
    public static final String LOOKUP_PICTURE_NOT_LOADED = "LOOKUP_PICTURE_NOT_LOADED";
    /** 422: what the barcode service sent is no picture that can be stored (FM-P-9). */
    public static final String LOOKUP_PICTURE_UNUSABLE = "LOOKUP_PICTURE_UNUSABLE";
    /** Field: only EAN-8, UPC-A, EAN-13 and GTIN-14 with the right check digit are looked up (FM-BC-4). */
    public static final String FIELD_BARCODE_NOT_SEARCHABLE = "BARCODE_NOT_SEARCHABLE";
    /** Field: a shipped barcode service has a fixed value here. */
    public static final String FIELD_PROVIDER_VALUE_FIXED = "PROVIDER_VALUE_FIXED";
    /** Field: no complete http or https address, or one with a user name, a fragment or a placeholder in the host. */
    public static final String FIELD_SERVICE_ADDRESS_INVALID = "SERVICE_ADDRESS_INVALID";
    /** Field: the address does not say where the barcode goes. */
    public static final String FIELD_BARCODE_PLACEHOLDER_MISSING = "BARCODE_PLACEHOLDER_MISSING";
    /** Field: no name of a request header, or one that GrocMan sets itself. */
    public static final String FIELD_HEADER_NAME_INVALID = "HEADER_NAME_INVALID";
    /** Field: a value sent in a header or an address has only printable ASCII characters, no space at either end. */
    public static final String FIELD_NOT_PRINTABLE_ASCII = "NOT_PRINTABLE_ASCII";
    /** Field: not a path such as {@code $.product.name} or {@code $.items[0].title}. */
    public static final String FIELD_JSON_PATH_INVALID = "JSON_PATH_INVALID";
    /** Field: the address leads to another server, so the stored secret must be entered again (Q-SEC-9). */
    public static final String FIELD_SECRET_REENTER = "SECRET_REENTER";

    // M1-B7: prices.
    /** 422: dishes have no prices (FM-PR-8). */
    public static final String DISH_HAS_NO_PRICES = "DISH_HAS_NO_PRICES";
    /** 422: only prices entered by hand can be changed or deleted; others can be excluded (FM-PR-3, FM-PR-4). */
    public static final String PRICE_NOT_MANUAL = "PRICE_NOT_MANUAL";
    /** Field: the price per stock unit is too small or too large to be stored (FM-PR-1). */
    public static final String FIELD_PRICE_OUT_OF_RANGE = "PRICE_OUT_OF_RANGE";
    /** Field: the day of an observation lies after today in the time zone of the installation. */
    public static final String FIELD_DATE_IN_FUTURE = "DATE_IN_FUTURE";
    /** Field: a period ends before it begins. */
    public static final String FIELD_PERIOD_REVERSED = "PERIOD_REVERSED";

    // --- stock (M2-B1: FM-S, FM-BK) --------------------------------------------------------------------------------
    /** 422: a stock entry has less than the booking takes (FM-S-2). */
    public static final String STOCK_AMOUNT_EXCEEDED = "STOCK_AMOUNT_EXCEEDED";
    /** 422: the stock entry is used up; only the reversal of the booking that closed it opens it again (FM-S-2). */
    public static final String STOCK_ENTRY_CLOSED = "STOCK_ENTRY_CLOSED";
    /** 422: later bookings changed the same stock entries; the problem lists them in {@code blockedBy} (FM-BK-3). */
    public static final String REVERSAL_BLOCKED = "REVERSAL_BLOCKED";
    /** 422: a reversal cannot be reversed (FM-BK-3). */
    public static final String REVERSAL_NOT_REVERSIBLE = "REVERSAL_NOT_REVERSIBLE";
    /** 422: an import booked it; the stock is corrected instead (FM-IMP-3). */
    public static final String REVERSAL_IMPORTED = "REVERSAL_IMPORTED";
    /** 409: the transaction has been reversed already (FM-BK-3). */
    public static final String ALREADY_REVERSED = "ALREADY_REVERSED";
    /** 422: the stock unit of {0} has changed since the booking, so its amounts cannot be restored (FM-BK-3). */
    public static final String REVERSAL_UNIT_CHANGED = "REVERSAL_UNIT_CHANGED";
    /**
     * 422, also field: the barcodes of {2} say what one {0} holds; it must be the purchase unit when the stock unit
     * becomes {1}, or these contents and the prices per {0} would be lost (FM-U-6, FM-P-4).
     */
    public static final String PACKAGE_UNIT_REQUIRED = "PACKAGE_UNIT_REQUIRED";
    /**
     * 422, also field: something of {1} is recorded in {0}, whose content only the barcodes say; another purchase unit
     * would take it from them (FM-P-4, D68).
     */
    public static final String PACKAGE_CONTENT_IN_USE = "PACKAGE_CONTENT_IN_USE";
    /** 422, also field: stock or bookings of {2} do not convert from {0} into the new stock unit {1} (FM-U-6). */
    public static final String STOCK_UNIT_NOT_CONVERTIBLE = "STOCK_UNIT_NOT_CONVERTIBLE";
    /** 422, also field: an amount of {2}, or its price, cannot be stored in the new stock unit {1} (FM-U-6). */
    public static final String STOCK_UNIT_OUT_OF_RANGE = "STOCK_UNIT_OUT_OF_RANGE";
    /** 409: the {@code Idempotency-Key} was used for another request (FM-BK-6). */
    public static final String IDEMPOTENCY_KEY_REUSED = "IDEMPOTENCY_KEY_REUSED";
    /** Field: no stock is kept of this product (FM-P-3). */
    public static final String FIELD_PRODUCT_NOT_STOCK_TRACKED = "PRODUCT_NOT_STOCK_TRACKED";
    // M2-B4: correction and journal.
    /** Field: it has no meaning for this kind of line, or beside another field of it (FM-BK-16). */
    public static final String FIELD_NOT_APPLICABLE = "NOT_APPLICABLE";
    /** Field: the correction would leave the stock entry as it is (FM-BK-16). */
    public static final String FIELD_NOTHING_CHANGED = "NOTHING_CHANGED";
    /** 422: the filter finds more rows than one file can have, {0} (FM-BK-18). */
    public static final String JOURNAL_EXPORT_TOO_LARGE = "JOURNAL_EXPORT_TOO_LARGE";
    // M2-B2: withdrawals.
    /** 422, also field: only {0} {1} of product {2} without a state are there; has {@code shortages}. */
    public static final String INSUFFICIENT_STOCK = "INSUFFICIENT_STOCK";
    /** Field of an {@link #INSUFFICIENT_STOCK}: the same for a line that takes from the state {3} (FM-BK-8). */
    public static final String FIELD_INSUFFICIENT_STOCK_IN_STATE = "INSUFFICIENT_STOCK_IN_STATE";
    // M2-B3a: opening, transfer, split (refusals of an entry or its amount name their fields, too).
    /** 422: the stock entry is open already (FM-BK-10). */
    public static final String STOCK_ENTRY_OPENED = "STOCK_ENTRY_OPENED";
    /** 422: the parts are the whole entry, nothing stays in it; what stays is not named as a part (FM-BK-13). */
    public static final String SPLIT_NOTHING_LEFT = "SPLIT_NOTHING_LEFT";
    /** Field: {0} is not meant for a freezer; the request has to confirm that it goes there (FM-BK-12). */
    public static final String FIELD_NOT_FREEZABLE = "NOT_FREEZABLE";
    /** Field: a transfer to the location where the stock already is (FM-BK-11). */
    public static final String FIELD_SAME_LOCATION = "SAME_LOCATION";
    // M2-B5a: names instead of ids.
    /** 422: names of the request that name no active record, or several; has {@code candidates} (API-SCRIPT-2). */
    public static final String NAME_NOT_RESOLVED = "NAME_NOT_RESOLVED";
    // M2-B3b: merge, state change (their refusals name the fields, too).
    /** 422: the entries to be merged differ in product or state (FM-BK-14). */
    public static final String MERGE_NOT_POSSIBLE = "MERGE_NOT_POSSIBLE";
    /** Field of a {@link #MERGE_NOT_POSSIBLE}: the target is of another product, {0}. */
    public static final String FIELD_MERGE_PRODUCT_DIFFERS = "MERGE_PRODUCT_DIFFERS";
    /** Field of a {@link #MERGE_NOT_POSSIBLE}: the target is in another state. */
    public static final String FIELD_MERGE_STATE_DIFFERS = "MERGE_STATE_DIFFERS";
    /** Field: the target of a merge is not one of its entries (FM-BK-14). */
    public static final String FIELD_MERGE_TARGET_UNKNOWN = "MERGE_TARGET_UNKNOWN";
    /** Field: "not opened" is asked for a merge of which a part is opened (FM-BK-14). */
    public static final String FIELD_MERGE_HAS_OPENED = "MERGE_HAS_OPENED";
    /** 422, also field: the product {0} has no such action in the present state of the entry (FM-ST-3). */
    public static final String STATE_CHANGE_NOT_POSSIBLE = "STATE_CHANGE_NOT_POSSIBLE";
    /** Field: the amount that comes out is 0 after rounding, or too large to be stored (FM-BK-14, FM-ST-4). */
    public static final String FIELD_RESULT_AMOUNT_OUT_OF_RANGE = "RESULT_AMOUNT_OUT_OF_RANGE";
    /** Field: the action leads to a state that is inactive and gets no new stock (FM-ST-3). */
    public static final String FIELD_TARGET_STATE_INACTIVE = "TARGET_STATE_INACTIVE";

    // --- mail and its settings (M2-B7a: FM-N-4, W23.2, Q-SEC-9) ----------------------------------------------------
    /** 422: no mail server or no sender address is set (W23.2). */
    public static final String MAIL_NOT_CONFIGURED = "MAIL_NOT_CONFIGURED";
    /** 422: the signed-in user has no e-mail address to send the test mail to. */
    public static final String MAIL_ADDRESS_MISSING = "MAIL_ADDRESS_MISSING";
    /** 422: no connection to the mail server. */
    public static final String MAIL_SERVER_UNREACHABLE = "MAIL_SERVER_UNREACHABLE";
    /** 422: no encrypted connection: not offered by the mail server, or its certificate is not trusted. */
    public static final String MAIL_ENCRYPTION_FAILED = "MAIL_ENCRYPTION_FAILED";
    /** 422: the mail server refused user name or password, or requires them. */
    public static final String MAIL_AUTHENTICATION_FAILED = "MAIL_AUTHENTICATION_FAILED";
    /** 422: the mail server refused the sender address. */
    public static final String MAIL_SENDER_REFUSED = "MAIL_SENDER_REFUSED";
    /** 422: the mail server refused the address of the recipient, or no mail can be sent to it. */
    public static final String MAIL_RECIPIENT_REFUSED = "MAIL_RECIPIENT_REFUSED";
    /** 422: the mail server refused the mail for now (reply 4xx); trying again later can help. */
    public static final String MAIL_TEMPORARILY_REFUSED = "MAIL_TEMPORARILY_REFUSED";
    /** 422: the mail server did not finish in time; the mail may have been sent nevertheless. */
    public static final String MAIL_TIMEOUT = "MAIL_TIMEOUT";
    /** 422: the mail server refused the mail for another reason. */
    public static final String MAIL_NOT_SENT = "MAIL_NOT_SENT";
    /** Field: neither the name of a server in ASCII nor its IP address. */
    public static final String FIELD_HOST_NAME_INVALID = "HOST_NAME_INVALID";
    /** Field: not an e-mail address (same text as {@code @Email}). */
    public static final String FIELD_EMAIL = "EMAIL";
    /** Field: not a list of record numbers such as {@code 3,17}. */
    public static final String FIELD_ID_LIST_INVALID = "ID_LIST_INVALID";
    /** Field: the change would lead a stored secret to another server; it must be entered again or deleted with it. */
    public static final String FIELD_STORED_SECRET_BOUND = "STORED_SECRET_BOUND";
    /** Field: no address of the form {@code https://host/path}, without user, query and fragment. */
    public static final String FIELD_WEB_ADDRESS_INVALID = "WEB_ADDRESS_INVALID";
    /** 409: an import is under way; there is one at a time. */
    public static final String IMPORT_RUNNING = "IMPORT_RUNNING";
    /** 422: address or key of Grocy is not stored. */
    public static final String GROCY_NOT_CONFIGURED = "GROCY_NOT_CONFIGURED";
    /** 422: Grocy does not answer as expected; the connection check tells more. */
    public static final String GROCY_NOT_READABLE = "GROCY_NOT_READABLE";
    /** 422: this Grocy is older than the import supports. */
    public static final String GROCY_VERSION_NOT_SUPPORTED = "GROCY_VERSION_NOT_SUPPORTED";

    private ErrorCodes() {
    }

    /** Field code of a bean-validation constraint: its simple annotation name in UPPER_SNAKE_CASE. */
    public static String constraintCode(String constraintName) {
        return constraintName.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(java.util.Locale.ROOT);
    }
}
