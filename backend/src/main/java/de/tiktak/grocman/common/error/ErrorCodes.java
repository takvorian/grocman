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
    /** 500: unexpected error; details only in the server log. */
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    /** Field: a value is required. */
    public static final String FIELD_REQUIRED = "REQUIRED";
    /** Field: the value has the wrong type or format. */
    public static final String FIELD_INVALID = "INVALID";
    /** Field: the request contains a property the endpoint does not know. */
    public static final String FIELD_UNKNOWN_PROPERTY = "UNKNOWN_PROPERTY";
    /** Field: the value is below the minimum {0}. */
    public static final String FIELD_MIN = "MIN";
    /** Field: the value is above the maximum {0}. */
    public static final String FIELD_MAX = "MAX";
    /** Field: the list cannot be sorted by field {0}. */
    public static final String FIELD_NOT_SORTABLE = "NOT_SORTABLE";

    /** Field: the name contains a control, invisible, private-use or unassigned character ({@code UniqueNames}). */
    public static final String FIELD_NAME_INVALID_CHARACTER = "NAME_INVALID_CHARACTER";
    /** Field: the name is too long for its column or its comparison key ({@code UniqueNames}). */
    public static final String FIELD_NAME_TOO_LONG = "NAME_TOO_LONG";
    /** Field: the user name breaks the rules: {0} to {1} characters, letters that reduce to a-z (ä, é: yes; ø, ł, Cyrillic: no), digits and . _ - @. */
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

    // --- settings (FM-SET) ---------------------------------------------------------------------------------------
    /** 422: the user has already stored the maximum number {0} of remembered views. */
    public static final String VIEW_STATE_LIMIT_REACHED = "VIEW_STATE_LIMIT_REACHED";
    /** Field: no setting with this key exists (for this scope). */
    public static final String FIELD_SETTING_UNKNOWN = "SETTING_UNKNOWN";
    /** Field: the setting occurs more than once in the request. */
    public static final String FIELD_SETTING_DUPLICATE = "SETTING_DUPLICATE";
    /** Field: the text contains NUL or an incomplete character (same text as {@code @StorableText}). */
    public static final String FIELD_TEXT_NOT_STORABLE = "STORABLE_TEXT";
    /** Field: the text is longer than {0} characters. */
    public static final String FIELD_TEXT_TOO_LONG = "TEXT_TOO_LONG";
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

    private ErrorCodes() {
    }

    /** Field code of a bean-validation constraint: its simple annotation name in UPPER_SNAKE_CASE. */
    public static String constraintCode(String constraintName) {
        return constraintName.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(java.util.Locale.ROOT);
    }
}
