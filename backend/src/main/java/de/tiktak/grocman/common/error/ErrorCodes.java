package de.tiktak.grocman.common.error;

/**
 * All stable error codes of the API (API-C-5), in one place.
 *
 * <p>Error codes ({@code code} of a problem response) have the text key {@code server.error.<CODE>}. Field codes
 * ({@code errors[].code}, constants starting with {@code FIELD_}) have the text key {@code server.validation.<CODE>};
 * field codes of bean-validation constraints are derived from the annotation ({@code @NotBlank} → {@code NOT_BLANK}).
 * A test checks that every constant has an English and German text. Modules add their codes here.
 */
public final class ErrorCodes {

    /** 400: one or more fields are invalid; details in {@code errors}. */
    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    /** 400: the request cannot be read (malformed JSON, missing or wrong parameter, unsupported header value). */
    public static final String MALFORMED_REQUEST = "MALFORMED_REQUEST";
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
}
