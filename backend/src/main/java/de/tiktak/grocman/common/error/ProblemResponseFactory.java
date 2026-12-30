package de.tiktak.grocman.common.error;

import de.tiktak.grocman.common.text.MessageNumbers;
import de.tiktak.grocman.common.text.MessageResolver;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Builds problem responses (API-C-5) with texts in the request language; used by {@link GlobalExceptionHandler} and
 * {@link ProblemErrorController}.
 */
@Component
public class ProblemResponseFactory {

    /** Longest client value echoed in a field message (H4); longer values are cut. */
    static final int MAX_ECHOED_LENGTH = 50;
    private static final String ERROR_KEY_PREFIX = "server.error.";
    private static final String VALIDATION_KEY_PREFIX = "server.validation.";
    private static final String ELLIPSIS = "…";

    private final MessageResolver messages;

    public ProblemResponseFactory(MessageResolver messages) {
        this.messages = messages;
    }

    /** The error code for a status without a more specific code. */
    public static String codeFor(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> ErrorCodes.MALFORMED_REQUEST;
            case 401 -> ErrorCodes.UNAUTHENTICATED;
            case 403 -> ErrorCodes.FORBIDDEN;
            case 404 -> ErrorCodes.NOT_FOUND;
            case 405 -> ErrorCodes.METHOD_NOT_ALLOWED;
            case 406, 415 -> ErrorCodes.MEDIA_TYPE_NOT_SUPPORTED;
            case 413 -> ErrorCodes.PAYLOAD_TOO_LARGE;
            default -> status.is4xxClientError() ? ErrorCodes.REQUEST_REJECTED : ErrorCodes.INTERNAL_ERROR;
        };
    }

    /** 400 {@code VALIDATION_FAILED} listing the invalid fields (may be empty). */
    public ResponseEntity<ProblemResponse> validation(List<FieldViolation> violations, String instance) {
        return problem(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, List.of(), fieldErrors(violations),
                instance, HttpHeaders.EMPTY);
    }

    /**
     * The problem of an expected error ({@link GrocmanException}); the fields it names become {@code errors}, absent
     * when it names none.
     */
    public ResponseEntity<ProblemResponse> problem(GrocmanException exception, String instance) {
        List<FieldViolation> violations = exception.getFieldViolations();
        return problem(exception.getStatus(), exception.getCode(), exception.getArgs(),
                violations.isEmpty() ? null : fieldErrors(violations),
                new Obstacles(exception.getBlockedBy(), exception.getShortages(), exception.getCandidates()), instance,
                exception.getHeaders());
    }

    /** The violations with their texts in the language of the request, also for an answer that is no problem. */
    public List<ProblemResponse.FieldErrorResponse> fieldErrors(List<FieldViolation> violations) {
        Locale locale = LocaleContextHolder.getLocale();
        return violations.stream()
                .map(violation -> new ProblemResponse.FieldErrorResponse(violation.field(), violation.code(),
                        fieldMessage(violation, locale)))
                .toList();
    }

    public ResponseEntity<ProblemResponse> problem(HttpStatusCode status, String code, List<Object> args,
            String instance) {
        return problem(status, code, args, null, instance, HttpHeaders.EMPTY);
    }

    public ResponseEntity<ProblemResponse> problem(HttpStatusCode status, String code, List<Object> args,
            List<ProblemResponse.FieldErrorResponse> errors, String instance, HttpHeaders extraHeaders) {
        return problem(status, code, args, errors, Obstacles.NONE, instance, extraHeaders);
    }

    /** What stands in the way of a request; an empty list is absent from the answer. */
    private record Obstacles(List<BlockingRecord> blockedBy, List<Shortage> shortages,
            List<NameCandidates> candidates) {

        private static final Obstacles NONE = new Obstacles(List.of(), List.of(), List.of());

        private static <T> @Nullable List<T> shown(List<T> obstacles) {
            return obstacles.isEmpty() ? null : obstacles;
        }
    }

    private ResponseEntity<ProblemResponse> problem(HttpStatusCode status, String code, List<Object> args,
            @Nullable List<ProblemResponse.FieldErrorResponse> errors, Obstacles obstacles, String instance,
            HttpHeaders extraHeaders) {
        Locale locale = LocaleContextHolder.getLocale();
        String detail = messages.resolve(ERROR_KEY_PREFIX + code, locale, args.stream()
                .map(arg -> MessageNumbers.localize(arg, locale)).toArray());
        String title = status instanceof HttpStatus known ? known.getReasonPhrase() : null;
        ProblemResponse body = new ProblemResponse(ProblemResponse.TYPE, title, status.value(), detail, instance, code,
                errors, Obstacles.shown(obstacles.blockedBy()), Obstacles.shown(obstacles.shortages()),
                Obstacles.shown(obstacles.candidates()));
        HttpHeaders headers = new HttpHeaders();
        headers.addAll(extraHeaders);
        headers.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        headers.setContentLanguage(locale);
        return ResponseEntity.status(status).headers(headers).body(body);
    }

    /** Text {@code server.validation.<code>}; a constraint without its own text gets the generic invalid-value text. */
    private String fieldMessage(FieldViolation violation, Locale locale) {
        String key = VALIDATION_KEY_PREFIX + violation.code();
        Object[] args = violation.args().stream().map(ProblemResponseFactory::capEchoedValue)
                .map(arg -> MessageNumbers.localize(arg, locale)).toArray();
        String message = messages.resolve(key, locale, args);
        return key.equals(message) ? messages.resolve(VALIDATION_KEY_PREFIX + ErrorCodes.FIELD_INVALID, locale) : message;
    }

    private static Object capEchoedValue(Object arg) {
        return arg instanceof CharSequence text && text.length() > MAX_ECHOED_LENGTH
                ? text.subSequence(0, MAX_ECHOED_LENGTH) + ELLIPSIS
                : arg;
    }
}
