package de.tiktak.grocman.common.error;

import de.tiktak.grocman.common.text.MessageResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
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
    private static final String ERROR_KEY_PREFIX = "server.error.";
    private static final String VALIDATION_KEY_PREFIX = "server.validation.";
    private static final String TYPE_MISMATCH = "TYPE_MISMATCH";

    private final MessageResolver messages;

    public GlobalExceptionHandler(MessageResolver messages) {
        this.messages = messages;
    }

    @ExceptionHandler(ValidationException.class)
    ResponseEntity<ProblemResponse> handleValidation(ValidationException ex, HttpServletRequest request) {
        return validationProblem(ex.getViolations(), request);
    }

    @ExceptionHandler(GrocmanException.class)
    ResponseEntity<ProblemResponse> handleGrocman(GrocmanException ex, HttpServletRequest request) {
        return problem(ex.getStatus(), ex.getCode(), ex.getArgs(), null, request);
    }

    @ExceptionHandler(BindException.class)
    ResponseEntity<ProblemResponse> handleBinding(BindException ex, HttpServletRequest request) {
        List<FieldViolation> violations = ex.getFieldErrors().stream().map(GlobalExceptionHandler::toViolation).toList();
        return validationProblem(violations, request);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ProblemResponse> handleMethodValidation(HandlerMethodValidationException ex,
            HttpServletRequest request) {
        List<FieldViolation> violations = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> toViolation(result.getMethodParameter().getParameterName(), error)))
                .toList();
        return validationProblem(violations, request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
            HttpServletRequest request) {
        return validationProblem(List.of(new FieldViolation(ex.getName(), ErrorCodes.FIELD_INVALID)), request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ProblemResponse> handleMissingParameter(MissingServletRequestParameterException ex,
            HttpServletRequest request) {
        return validationProblem(
                List.of(new FieldViolation(ex.getParameterName(), ErrorCodes.FIELD_REQUIRED)), request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ProblemResponse> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        if (ex.getCause() instanceof MismatchedInputException mismatch && !mismatch.getPath().isEmpty()) {
            String code = mismatch instanceof UnrecognizedPropertyException
                    ? ErrorCodes.FIELD_UNKNOWN_PROPERTY
                    : ErrorCodes.FIELD_INVALID;
            return validationProblem(List.of(new FieldViolation(jsonPath(mismatch), code)), request);
        }
        return problem(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, List.of(), null, request);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ProblemResponse> handleOptimisticLock(OptimisticLockingFailureException ex,
            HttpServletRequest request) {
        LOG.debug("Optimistic lock conflict", ex);
        return problem(HttpStatus.CONFLICT, ErrorCodes.CONCURRENT_MODIFICATION, List.of(), null, request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ProblemResponse> handleDataIntegrity(DataIntegrityViolationException ex,
            HttpServletRequest request) {
        // The database message may contain the rejected values (personal data, Q-NF-4): debug level only.
        LOG.debug("Database constraint violated", ex);
        return problem(HttpStatus.CONFLICT, ErrorCodes.CONSTRAINT_VIOLATION, List.of(), null, request);
    }

    /** Remaining Spring MVC exceptions keep their status; anything else is an unexpected 500. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemResponse> handleOther(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
            HttpStatusCode status = errorResponse.getStatusCode();
            return problem(status, codeFor(status), List.of(), null, request, errorResponse.getHeaders());
        }
        LOG.error("Unexpected error in {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCodes.INTERNAL_ERROR, List.of(), null, request);
    }

    private static String codeFor(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> ErrorCodes.NOT_FOUND;
            case 405 -> ErrorCodes.METHOD_NOT_ALLOWED;
            case 406, 415 -> ErrorCodes.MEDIA_TYPE_NOT_SUPPORTED;
            default -> ErrorCodes.MALFORMED_REQUEST;
        };
    }

    private ResponseEntity<ProblemResponse> validationProblem(List<FieldViolation> violations,
            HttpServletRequest request) {
        Locale locale = LocaleContextHolder.getLocale();
        List<ProblemResponse.FieldErrorResponse> errors = violations.stream()
                .map(violation -> new ProblemResponse.FieldErrorResponse(violation.field(), violation.code(),
                        messages.resolve(VALIDATION_KEY_PREFIX + violation.code(), locale,
                                violation.args().toArray())))
                .toList();
        return problem(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, List.of(), errors, request);
    }

    private ResponseEntity<ProblemResponse> problem(HttpStatusCode status, String code, List<Object> args,
            List<ProblemResponse.FieldErrorResponse> errors, HttpServletRequest request) {
        return problem(status, code, args, errors, request, HttpHeaders.EMPTY);
    }

    private ResponseEntity<ProblemResponse> problem(HttpStatusCode status, String code, List<Object> args,
            List<ProblemResponse.FieldErrorResponse> errors, HttpServletRequest request, HttpHeaders extraHeaders) {
        String detail = messages.resolve(ERROR_KEY_PREFIX + code, LocaleContextHolder.getLocale(), args.toArray());
        String title = status instanceof HttpStatus known ? known.getReasonPhrase() : null;
        ProblemResponse body = new ProblemResponse(ProblemResponse.TYPE, title, status.value(), detail,
                request.getRequestURI(), code, errors);
        HttpHeaders headers = new HttpHeaders();
        headers.addAll(extraHeaders);
        headers.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        headers.setContentLanguage(LocaleContextHolder.getLocale());
        return ResponseEntity.status(status).headers(headers).body(body);
    }

    private static FieldViolation toViolation(FieldError error) {
        return toViolation(error.getField(), error);
    }

    private static FieldViolation toViolation(String field, MessageSourceResolvable error) {
        String[] codes = error.getCodes();
        String constraint = codes == null || codes.length == 0 ? TYPE_MISMATCH : constantCase(codes[codes.length - 1]);
        if (TYPE_MISMATCH.equals(constraint)) {
            return new FieldViolation(field, ErrorCodes.FIELD_INVALID);
        }
        Object[] args = error.getArguments() == null ? new Object[0] : error.getArguments();
        // Spring puts the field itself first, then the constraint attributes sorted by name (e.g. max, min);
        // string attributes are wrapped as resolvables whose default message is the value.
        return new FieldViolation(field, constraint, Arrays.stream(args)
                .filter(arg -> !(arg instanceof DefaultMessageSourceResolvable))
                .map(arg -> arg instanceof MessageSourceResolvable value ? value.getDefaultMessage() : arg)
                .toArray());
    }

    private static String constantCase(String constraintName) {
        return constraintName.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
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
