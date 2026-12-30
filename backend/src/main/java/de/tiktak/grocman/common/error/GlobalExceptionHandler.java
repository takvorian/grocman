package de.tiktak.grocman.common.error;

import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Stream;
import org.apache.catalina.connector.ClientAbortException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.validation.BindException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * Turns every exception of a request into an RFC 9457 problem response (API-C-5): {@code code}, {@code detail} from
 * {@code server.error.<CODE>} and, for validation, {@code errors} from {@code server.validation.<CODE>}, all in the
 * language of {@code Accept-Language}. Unexpected exceptions become 500 {@code INTERNAL_ERROR} without details and
 * are logged with stack trace.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ProblemResponseFactory problems;

    public GlobalExceptionHandler(ProblemResponseFactory problems) {
        this.problems = problems;
    }

    @ExceptionHandler(ValidationException.class)
    ResponseEntity<ProblemResponse> handleValidation(ValidationException ex, HttpServletRequest request) {
        return problems.validation(ex.getViolations(), request.getRequestURI());
    }

    @ExceptionHandler(GrocmanException.class)
    ResponseEntity<ProblemResponse> handleGrocman(GrocmanException ex, HttpServletRequest request) {
        if (ex.getCause() != null) {
            ConcurrencyFailures.classify(ex.getCause()).ifPresent(failure -> log(failure, ex, request));
        }
        return problems.problem(ex, request.getRequestURI());
    }

    @ExceptionHandler(BindException.class)
    ResponseEntity<ProblemResponse> handleBinding(BindException ex, HttpServletRequest request) {
        return problems.validation(BindingViolations.of("", ex), request.getRequestURI());
    }

    /** Constraints on plain parameters and on elements of {@code @Valid} list bodies, with the full path. */
    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ProblemResponse> handleMethodValidation(HandlerMethodValidationException ex,
            HttpServletRequest request) {
        List<FieldViolation> violations = ex.getParameterValidationResults().stream()
                .flatMap(GlobalExceptionHandler::violations)
                .toList();
        return problems.validation(violations, request.getRequestURI());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
            HttpServletRequest request) {
        return problems.validation(List.of(new FieldViolation(ex.getName(), ErrorCodes.FIELD_INVALID)),
                request.getRequestURI());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ProblemResponse> handleMissingParameter(MissingServletRequestParameterException ex,
            HttpServletRequest request) {
        return problems.validation(List.of(new FieldViolation(ex.getParameterName(), ErrorCodes.FIELD_REQUIRED)),
                request.getRequestURI());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ProblemResponse> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        if (ex.getCause() instanceof MismatchedInputException mismatch && !mismatch.getPath().isEmpty()) {
            String code = mismatch instanceof UnrecognizedPropertyException
                    ? ErrorCodes.FIELD_UNKNOWN_PROPERTY
                    : ErrorCodes.FIELD_INVALID;
            return problems.validation(List.of(new FieldViolation(jsonPath(mismatch), code)),
                    request.getRequestURI());
        }
        return problems.problem(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, List.of(),
                request.getRequestURI());
    }

    /**
     * A multipart request the container cannot parse (no boundary, body ending early, a file name with NUL): 400
     * {@code MALFORMED_REQUEST}. Too large stays 413 ({@code MaxUploadSizeExceededException}). The parser's message
     * contains the file name (user input, Q-NF-4): logged at DEBUG without it.
     */
    @ExceptionHandler(MultipartException.class)
    ResponseEntity<ProblemResponse> handleMultipart(MultipartException ex, HttpServletRequest request) {
        if (ex instanceof MaxUploadSizeExceededException) {
            return handleOther(ex, request);
        }
        LOG.debug("Unreadable multipart request in {} {} ({})", request.getMethod(), routePattern(request),
                NestedExceptionUtils.getMostSpecificCause(ex).getClass().getName());
        return problems.problem(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, List.of(),
                request.getRequestURI());
    }

    /**
     * A query Tomcat cannot decode ({@code %zz}) or with too many parameters, wherever it is read first, also in an
     * endpoint of the actuator. The message contains the parameter (user input, Q-NF-4).
     */
    @ExceptionHandler(InvalidParameterException.class)
    ResponseEntity<ProblemResponse> handleUnreadableParameters(InvalidParameterException ex,
            HttpServletRequest request) {
        LOG.debug("Unreadable parameters in {} {}", request.getMethod(), routePattern(request));
        return problems.problem(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, List.of(),
                request.getRequestURI());
    }

    /** Optimistic and pessimistic locking failures, lock timeouts, deadlock losers: 409 (Q-NF-2). */
    @ExceptionHandler(ConcurrencyFailureException.class)
    ResponseEntity<ProblemResponse> handleConcurrencyFailure(ConcurrencyFailureException ex,
            HttpServletRequest request) {
        return ConcurrencyFailures.classify(ex).map(failure -> concurrentModification(failure, ex, request))
                .orElseGet(() -> unexpected(ex, request));
    }

    /**
     * Uniqueness and foreign keys are conflicts with existing data (409). Any other value the database rejects (too
     * long, out of range, not null) should have been caught by validation: 400 without field, logged at ERROR as a gap
     * with exception class, SQLState, constraint name, method and route, but without message or values.
     * The database message may contain the rejected values (personal data, Q-NF-4): it is logged at DEBUG only.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ProblemResponse> handleDataIntegrity(DataIntegrityViolationException ex,
            HttpServletRequest request) {
        LOG.debug("Database rejected a change", ex);
        if (isConflictWithExistingData(ex)) {
            return problems.problem(HttpStatus.CONFLICT, ErrorCodes.CONSTRAINT_VIOLATION, List.of(),
                    request.getRequestURI());
        }
        // Never the exception message: databases put row values into it ("Failing row contains (…)").
        LOG.error("Validation gap: the database rejected a value in {} {} ({}, SQLState {}, constraint {}); "
                + "add bean validation for it", request.getMethod(), routePattern(request),
                NestedExceptionUtils.getMostSpecificCause(ex).getClass().getName(), sqlState(ex), constraintName(ex));
        return problems.validation(List.of(), request.getRequestURI());
    }

    /**
     * The client went away while its answer was written: no error of the application and nobody left to answer. Every
     * other answer that cannot be written is an unexpected 500.
     *
     * @return {@code null}: nothing is written
     */
    @ExceptionHandler({HttpMessageNotWritableException.class, AsyncRequestNotUsableException.class,
            ClientAbortException.class})
    @Nullable ResponseEntity<ProblemResponse> handleUnwritable(Exception ex, HttpServletRequest request) {
        if (!LostConnections.isCauseOf(ex)) {
            return handleOther(ex, request);
        }
        LOG.debug("The client went away during the answer to {} {} ({})", request.getMethod(), routePattern(request),
                NestedExceptionUtils.getMostSpecificCause(ex).getClass().getName());
        return null;
    }

    /** Remaining Spring MVC exceptions keep their status; anything else is an unexpected 500. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemResponse> handleOther(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
            HttpStatusCode status = errorResponse.getStatusCode();
            return problems.problem(status, ProblemResponseFactory.codeFor(status), List.of(), null,
                    request.getRequestURI(), errorResponse.getHeaders());
        }
        return ConcurrencyFailures.classify(ex).map(failure -> concurrentModification(failure, ex, request))
                .orElseGet(() -> unexpected(ex, request));
    }

    private ResponseEntity<ProblemResponse> unexpected(Exception ex, HttpServletRequest request) {
        LOG.error("Unexpected error in {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problems.problem(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCodes.INTERNAL_ERROR, List.of(),
                request.getRequestURI());
    }

    /** A failure caused by a concurrent change (see {@link ConcurrencyFailures}): 409. */
    private ResponseEntity<ProblemResponse> concurrentModification(ConcurrencyFailures.Failure failure, Exception ex,
            HttpServletRequest request) {
        log(failure, ex, request);
        return problems.problem(HttpStatus.CONFLICT, ErrorCodes.CONCURRENT_MODIFICATION, List.of(),
                request.getRequestURI());
    }

    /**
     * Lock waits and deadlocks are logged at WARN in one line without message or values; routine conflicts at DEBUG.
     */
    private static void log(ConcurrencyFailures.Failure failure, Exception ex, HttpServletRequest request) {
        if (failure.lockWait()) {
            LOG.warn("Lock failure answered with 409: {} (SQLState {}, vendor code {}) in {} {}", failure.kind(),
                    failure.sqlState(), failure.vendorCode(), request.getMethod(), routePattern(request));
        }
        LOG.debug("Concurrent modification", ex);
    }

    private static boolean isConflictWithExistingData(DataIntegrityViolationException ex) {
        if (ex instanceof DuplicateKeyException) {
            return true;
        }
        Throwable cause = ex.getCause();
        while (cause != null && !(cause instanceof ConstraintViolationException)) {
            cause = cause.getCause();
        }
        return cause instanceof ConstraintViolationException violation
                && (violation.getKind() == ConstraintViolationException.ConstraintKind.UNIQUE
                        || violation.getKind() == ConstraintViolationException.ConstraintKind.FOREIGN_KEY);
    }

    private static Object routePattern(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? request.getRequestURI() : pattern;
    }

    private static String constraintName(DataIntegrityViolationException ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return violation.getConstraintName();
            }
        }
        return null;
    }

    private static String sqlState(DataIntegrityViolationException ex) {
        return NestedExceptionUtils.getMostSpecificCause(ex) instanceof SQLException sql ? sql.getSQLState() : null;
    }

    private static Stream<FieldViolation> violations(ParameterValidationResult result) {
        String path = result.getMethodParameter().getParameterName() + elementSuffix(result);
        if (result instanceof ParameterErrors errors) {
            return BindingViolations.of(path, errors).stream();
        }
        return result.getResolvableErrors().stream().map(error -> BindingViolations.of(path, error));
    }

    private static String elementSuffix(ParameterValidationResult result) {
        if (result.getContainerIndex() != null) {
            return "[" + result.getContainerIndex() + "]";
        }
        return result.getContainerKey() != null ? "[" + result.getContainerKey() + "]" : "";
    }

    private static String jsonPath(MismatchedInputException ex) {
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference reference : ex.getPath()) {
            if (reference.getPropertyName() != null) {
                path.append(path.isEmpty() ? "" : ".").append(reference.getPropertyName());
            } else {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.toString();
    }
}
