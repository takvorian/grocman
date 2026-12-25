package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.common.json.ExternalJson;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/**
 * Asks a service for JSON and sorts out every answer that is none (FM-BC-3); for all providers. HTTP 200 and 404 are
 * read by the provider, everything else means the same for all of them.
 */
@Component
public class ServiceRequests {

    private static final int OK = 200;
    private static final int UNAUTHORIZED = 401;
    private static final int FORBIDDEN = 403;
    static final int NOT_FOUND = 404;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int UNAVAILABLE = 503;
    private static final int FIRST_REDIRECT = 300;
    private static final int LAST_REDIRECT = 399;
    /** A complete product of Open Food Facts has about 200 KiB. */
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    /** D34 (c): how long a service that says "too much" is left alone when it names no time. */
    static final Duration DEFAULT_PAUSE = Duration.ofMinutes(1);
    static final Duration LONGEST_PAUSE = Duration.ofHours(1);

    private final WebRequests web;
    private final ExternalJson json;
    private final Clock clock;

    ServiceRequests(WebRequests web, ExternalJson json, Clock clock) {
        this.web = web;
        this.json = json;
        this.clock = clock;
    }

    /** The answer of a service that is JSON, with its status 200 or 404. */
    record JsonAnswer(int status, JsonNode root) {
    }

    /**
     * @param headers sent besides the application's own; an {@code Accept} among them replaces the default one
     * @param withoutSecrets hides the secrets of the request in the raw answer, which people see
     * @param read turns the JSON of an answer with status 200 or 404 into the outcome; it gets the untouched
     *     text
     */
    ProviderAnswer ask(URI address, Map<String, String> headers, NetworkScope scope, ProviderAccess access,
            UnaryOperator<String> withoutSecrets, Function<JsonAnswer, LookupOutcome> read) {
        Map<String, String> all = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        all.put("Accept", "application/json");
        all.putAll(headers);
        all.put("User-Agent", access.userAgent());
        WebAnswer answer;
        try {
            answer = web.get(new WebCall(address, all, scope, access.timeout(), MAX_BYTES));
        } catch (WebFailure failure) {
            return ProviderAnswer.failed(failure.reason());
        }
        String text = new String(answer.body(), StandardCharsets.UTF_8);
        return ProviderAnswer.of(outcome(answer, text, read),
                RawAnswer.of(answer.status(), withoutSecrets.apply(text)));
    }

    private LookupOutcome outcome(WebAnswer answer, String text, Function<JsonAnswer, LookupOutcome> read) {
        int status = answer.status();
        if (status == OK || status == NOT_FOUND) {
            return read(status, text, read);
        }
        if (status == TOO_MANY_REQUESTS || status == UNAVAILABLE) {
            return new LookupOutcome.Failed(LookupFailure.RATE_LIMITED, pause(answer.retryAfter()));
        }
        if (status == UNAUTHORIZED || status == FORBIDDEN) {
            return new LookupOutcome.Failed(LookupFailure.ACCESS_DENIED);
        }
        return new LookupOutcome.Failed(status >= FIRST_REDIRECT && status <= LAST_REDIRECT
                ? LookupFailure.REDIRECTED : LookupFailure.HTTP_ERROR);
    }

    private LookupOutcome read(int status, String text, Function<JsonAnswer, LookupOutcome> read) {
        JsonNode root;
        try {
            root = json.mapper().readTree(text);
        } catch (JacksonException notJson) {
            root = json.mapper().missingNode();
        }
        return read.apply(new JsonAnswer(status, root));
    }

    /** {@code Retry-After} as seconds or as a date, at most an hour. */
    private Duration pause(@Nullable String retryAfter) {
        if (retryAfter == null) {
            return DEFAULT_PAUSE;
        }
        Duration named;
        try {
            named = retryAfter.strip().matches("\\d{1,9}") ? Duration.ofSeconds(Long.parseLong(retryAfter.strip()))
                    : Duration.between(clock.instant(), ZonedDateTime.parse(retryAfter.strip(),
                            DateTimeFormatter.RFC_1123_DATE_TIME).toInstant());
        } catch (DateTimeException unreadable) {
            return DEFAULT_PAUSE;
        }
        if (named.compareTo(LONGEST_PAUSE) > 0) {
            return LONGEST_PAUSE;
        }
        return named.isPositive() ? named : DEFAULT_PAUSE;
    }
}
