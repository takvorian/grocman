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
    /** Any other 4xx status without a more specific code (e.g. 403 before the security module, 414, 431). */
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

    private ErrorCodes() {
    }

    /** Field code of a bean-validation constraint: its simple annotation name in UPPER_SNAKE_CASE. */
    public static String constraintCode(String constraintName) {
        return constraintName.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(java.util.Locale.ROOT);
    }
}
