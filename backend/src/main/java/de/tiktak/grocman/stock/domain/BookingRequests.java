package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ReferenceDeletions;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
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
 * <p>Keys belong to their user and are deleted with them; {@link IdempotencyCleanUp} removes those older than
 * {@link #RETENTION}, so the table holds no more than the bookings of that time.
 */
@Service
public class BookingRequests {

    /** The request header with the key. */
    public static final String HEADER = "Idempotency-Key";
    /** How long a repetition is recognised: longer than an app stays offline. */
    static final Duration RETENTION = Duration.ofDays(30);

    /** The user was deleted while the request ran. */
    private static final List<String> USER_FOREIGN_KEY = List.of("fk_idempotency_record_user");
    private static final Pattern UUID_FORMAT =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final String HASH = "SHA-256";

    private final IdempotencyRecordRepository keys;
    private final CurrentUser currentUser;
    private final JsonMapper json;
    private final TransactionTemplate transactions;

    BookingRequests(IdempotencyRecordRepository keys, CurrentUser currentUser, JsonMapper json,
            PlatformTransactionManager transactionManager) {
        this.keys = keys;
        this.currentUser = currentUser;
        this.json = json;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Books and answers, or repeats the answer of the first request with this key: the same status and body.
     *
     * @param key value of the header {@value #HEADER}
     * @param operation what is requested, including ids of the path: the same key for something else is refused
     * @param request the request body
     * @param booking books in the transaction of this method and makes the answer
     * @throws ValidationException 400 on {@value #HEADER}: {@code REQUIRED}, {@code INVALID} (no UUID)
     * @throws ConflictException 409 {@code IDEMPOTENCY_KEY_REUSED} for another request with the same key,
     *     {@code CONCURRENT_MODIFICATION} when the user was deleted meanwhile
     */
    public <T> BookingAnswer<T> once(@Nullable String key, String operation, Object request, Supplier<T> booking) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("A booking request needs a transaction of its own (FM-BK-6)");
        }
        String requestKey = requireUuid(key);
        long userId = currentUser.require().id();
        String fingerprint = fingerprint(operation, request);
        Optional<IdempotencyRecord> known = keys.findByUserIdAndRequestKey(userId, requestKey);
        if (known.isPresent()) {
            return BookingAnswer.stored(repeated(known.get(), fingerprint));
        }
        try {
            return BookingAnswer.stored(transactions.execute(
                    _ -> book(new IdempotencyRecord(userId, requestKey, fingerprint), booking)));
        } catch (RepeatedRequestException repeated) {
            return keys.findByUserIdAndRequestKey(userId, requestKey)
                    .map(first -> BookingAnswer.<T>stored(repeated(first, fingerprint)))
                    .orElseThrow(() -> new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION));
        }
    }

    private byte[] book(IdempotencyRecord key, Supplier<?> booking) {
        IdempotencyRecord stored = ReferenceDeletions.translate(() -> UniqueViolations.translate(
                () -> keys.saveAndFlush(key), IdempotencyRecord.UNIQUE_CONSTRAINT, RepeatedRequestException::new),
                USER_FOREIGN_KEY);
        byte[] answer = json.writeValueAsBytes(booking.get());
        stored.setAnswer(answer);
        keys.save(stored);
        return answer;
    }

    private static byte[] repeated(IdempotencyRecord first, String fingerprint) {
        if (!first.getFingerprint().equals(fingerprint)) {
            throw new ConflictException(ErrorCodes.IDEMPOTENCY_KEY_REUSED);
        }
        return first.getAnswer();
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
