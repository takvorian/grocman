package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs a booking request once, however often it is sent (FM-BK-6, API-C-7). The key is stored first, in the same
 * {@code READ_COMMITTED} transaction as the booking and its answer: a repetition that arrives meanwhile waits at the
 * unique constraint and then gets the first answer, and a booking that fails leaves no key behind.
 *
 * <p>Keys belong to their user and are kept for {@link #RETENTION}; each new key of a user removes the user's older
 * ones, so the table holds no more than the bookings of that time.
 */
@Service
public class BookingRequests {

    /** The request header with the key. */
    public static final String HEADER = "Idempotency-Key";
    /** How long a repetition is recognised: longer than an app stays offline. */
    static final Duration RETENTION = Duration.ofDays(30);

    /** Old keys removed by one booking: more than the one it adds, and few enough not to delay it. */
    private static final Limit MOST_REMOVED = Limit.of(100);
    private static final Pattern UUID_FORMAT =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final String HASH = "SHA-256";

    private final IdempotencyRecordRepository keys;
    private final CurrentUser currentUser;
    private final JsonMapper json;
    private final Clock clock;
    private final TransactionTemplate transactions;

    BookingRequests(IdempotencyRecordRepository keys, CurrentUser currentUser, JsonMapper json, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.keys = keys;
        this.currentUser = currentUser;
        this.json = json;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Books and answers, or repeats the answer of the first request with this key.
     *
     * @param key value of the header {@value #HEADER}
     * @param operation what is requested, including ids of the path: the same key for something else is refused
     * @param request the request body
     * @param booking books in the transaction of this method and makes the answer
     * @throws ValidationException 400 on {@value #HEADER}: {@code REQUIRED}, {@code INVALID} (no UUID)
     * @throws ConflictException 409 {@code IDEMPOTENCY_KEY_REUSED} for another request with the same key
     */
    public <T> T once(@Nullable String key, String operation, Object request, Class<T> answerType,
            Supplier<T> booking) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("A booking request needs a transaction of its own (FM-BK-6)");
        }
        String requestKey = requireUuid(key);
        long userId = currentUser.require().id();
        String fingerprint = fingerprint(operation, request);
        Optional<IdempotencyRecord> known = keys.findByUserIdAndRequestKey(userId, requestKey);
        if (known.isPresent()) {
            return repeated(known.get(), fingerprint, answerType);
        }
        try {
            return transactions.execute(_ -> book(new IdempotencyRecord(userId, requestKey, fingerprint), booking));
        } catch (RepeatedRequestException repeated) {
            return keys.findByUserIdAndRequestKey(userId, requestKey)
                    .map(first -> repeated(first, fingerprint, answerType))
                    .orElseThrow(() -> new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION));
        }
    }

    private <T> T book(IdempotencyRecord key, Supplier<T> booking) {
        IdempotencyRecord stored = UniqueViolations.translate(() -> keys.saveAndFlush(key),
                IdempotencyRecord.UNIQUE_CONSTRAINT, RepeatedRequestException::new);
        removeOldKeys();
        T answer = booking.get();
        stored.setAnswer(json.writeValueAsBytes(answer));
        keys.save(stored);
        return answer;
    }

    private void removeOldKeys() {
        List<Long> old = keys.findIdsOlderThan(currentUser.require().id(), clock.instant().minus(RETENTION),
                MOST_REMOVED);
        if (!old.isEmpty()) {
            keys.deleteByIds(old);
        }
    }

    private <T> T repeated(IdempotencyRecord first, String fingerprint, Class<T> answerType) {
        if (!first.getFingerprint().equals(fingerprint)) {
            throw new ConflictException(ErrorCodes.IDEMPOTENCY_KEY_REUSED);
        }
        return json.readValue(first.getAnswer(), answerType);
    }

    private static String requireUuid(@Nullable String key) {
        String value = key == null ? "" : key.strip().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            throw new ValidationException(new FieldViolation(HEADER, ErrorCodes.FIELD_REQUIRED));
        }
        if (!UUID_FORMAT.matcher(value).matches()) {
            throw new ValidationException(new FieldViolation(HEADER, ErrorCodes.FIELD_INVALID));
        }
        return value;
    }

    /** A hash of the request as it was understood: white space and the order of its properties do not matter. */
    private String fingerprint(String operation, Object request) {
        try {
            MessageDigest digest = MessageDigest.getInstance(HASH);
            digest.update(operation.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) '\n');
            return HexFormat.of().formatHex(digest.digest(json.writeValueAsBytes(request)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Another request with this key was committed while this one waited. */
    private static final class RepeatedRequestException extends RuntimeException {

        private static final long serialVersionUID = 1L;
    }
}
