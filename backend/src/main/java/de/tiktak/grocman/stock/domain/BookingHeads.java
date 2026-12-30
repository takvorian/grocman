package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.BookingTypeSetup;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.key.domain.KeyView;
import de.tiktak.grocman.key.domain.ShippedKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Checks what every booking type has in common: its key (FM-BK-4) and its time (FM-BK-5). */
@Component
class BookingHeads {

    static final String KEY_FIELD = "keyId";
    static final String OCCURRED_AT_FIELD = "occurredAt";
    /** How far the clock of a client may be ahead: a time within it means now. */
    static final Duration CLOCK_TOLERANCE = Duration.ofMinutes(5);

    private final BookingTypeService bookingTypes;
    private final BookingKeyService keys;
    private final Clock clock;

    BookingHeads(BookingTypeService bookingTypes, BookingKeyService keys, Clock clock) {
        this.bookingTypes = bookingTypes;
        this.keys = keys;
        this.clock = clock;
    }

    /** The transaction to book; only usable when nothing was added to {@code violations}. */
    TransactionDraft check(BookingType type, BookingHead head, List<FieldViolation> violations) {
        return check(type, KEY_FIELD, head, violations);
    }

    /** @param keyField how the request names the key: one that books several types has a key for each */
    TransactionDraft check(BookingType type, String keyField, BookingHead head, List<FieldViolation> violations) {
        checkKey(type, keyField, head.keyId(), violations);
        return new TransactionDraft(type, head.keyId(), occurredAt(head, violations), head.source(), head.note(),
                null, null);
    }

    /**
     * The same for a preview, which shows a missing key instead of refusing it; only usable when nothing was added to
     * {@code violations}.
     */
    PreviewHead preview(BookingType type, BookingHead head, List<FieldViolation> violations) {
        return preview(type, KEY_FIELD, head, violations);
    }

    /** @param keyField see {@link #check(BookingType, String, BookingHead, List)} */
    PreviewHead preview(BookingType type, String keyField, BookingHead head, List<FieldViolation> violations) {
        if (head.keyId() != null) {
            checkKey(type, keyField, head.keyId(), violations);
        }
        Instant occurredAt = occurredAt(head, violations);
        KeyTag key = proposedKey(type, head).flatMap(id -> keys.findTags(List.of(id)).stream().findFirst())
                .orElse(null);
        return new PreviewHead(occurredAt, key, bookingTypes.setup(type).required());
    }

    /**
     * FM-BK-5: now unless the request names an earlier time. A time up to {@link #CLOCK_TOLERANCE} ahead comes from a
     * client whose clock is fast and is stored as now; a later one is refused.
     */
    Instant occurredAt(BookingHead head, List<FieldViolation> violations) {
        Instant now = TimePrecision.toStored(clock.instant());
        Instant named = head.occurredAt();
        if (named == null) {
            return now;
        }
        if (named.isAfter(now.plus(CLOCK_TOLERANCE))) {
            violations.add(new FieldViolation(OCCURRED_AT_FIELD, ErrorCodes.FIELD_DATE_IN_FUTURE));
        }
        return named.isAfter(now) ? now : named;
    }

    /** FM-BK-4: the key asked for, else the default key. */
    Optional<Long> proposedKey(BookingType type, BookingHead head) {
        return head.keyId() != null ? Optional.of(head.keyId())
                : bookingTypes.setup(type).defaultKey().map(BookingTypeSetup.KeyChoice::id);
    }

    /** A shipped key a booking of the type can carry now, whatever it is called. */
    Optional<Long> findOffered(BookingType type, ShippedKey shipped) {
        return keys.findShipped(shipped).map(KeyView::id).filter(id -> bookingTypes.setup(type).keys().stream()
                .anyMatch(key -> key.id() == id));
    }

    /** A key that is given must be an active one of the booking type's key type; a required one must be given. */
    private void checkKey(BookingType type, String field, @Nullable Long keyId, List<FieldViolation> violations) {
        BookingTypeSetup setup = bookingTypes.setup(type);
        if (keyId == null) {
            if (setup.required()) {
                violations.add(new FieldViolation(field, ErrorCodes.FIELD_REQUIRED));
            }
        } else if (setup.keys().stream().noneMatch(key -> key.id() == keyId)) {
            violations.add(new FieldViolation(field, isInactiveKeyOf(setup, keyId)
                    ? ErrorCodes.FIELD_REFERENCE_INACTIVE : ErrorCodes.FIELD_UNKNOWN_ID));
        }
    }

    private boolean isInactiveKeyOf(BookingTypeSetup setup, long keyId) {
        return setup.keyType() != null && keys.findTags(List.of(keyId)).stream()
                .anyMatch(key -> key.keyType().id() == setup.keyType().id());
    }
}
