package de.tiktak.grocman.common.error;

import java.io.Serial;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * Base class of all expected errors (API-C-5). Carries a stable {@link ErrorCodes code}, the HTTP status and the
 * arguments for the text {@code server.error.<code>}. The Java message is technical (code only) and never shown
 * to users. Throw one of the subclasses.
 */
public abstract class GrocmanException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String code;
    private final HttpStatus status;
    private final transient List<Object> args;

    protected GrocmanException(HttpStatus status, String code, Object... args) {
        super(code);
        this.code = code;
        this.status = status;
        this.args = Collections.unmodifiableList(Arrays.asList(args.clone()));
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public List<Object> getArgs() {
        return args;
    }

    /**
     * The fields the error belongs to, rendered as {@code errors} like those of a validation error, so that a form can
     * show the message at the field (e.g. {@code NAME_NOT_UNIQUE} at {@code name}); none unless a subclass names them.
     */
    public List<FieldViolation> getFieldViolations() {
        return List.of();
    }

    /** The records that stand in the way, rendered as {@code blockedBy}; none unless a subclass names them. */
    public List<BlockingRecord> getBlockedBy() {
        return List.of();
    }

    /** The amounts that are not there, rendered as {@code shortages}; none unless a subclass names them. */
    public List<Shortage> getShortages() {
        return List.of();
    }

    /** What names of the request may have meant, rendered as {@code candidates}; none unless a subclass has some. */
    public List<NameCandidates> getCandidates() {
        return List.of();
    }

    /** Additional response headers, e.g. {@code Retry-After}; none unless a subclass overrides this. */
    public HttpHeaders getHeaders() {
        return HttpHeaders.EMPTY;
    }
}
