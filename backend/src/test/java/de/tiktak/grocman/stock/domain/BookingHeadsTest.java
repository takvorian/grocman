package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.BookingTypeSetup;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.key.domain.KeyTypeRef;
import de.tiktak.grocman.key.domain.KeyUsage;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Key and time of a booking (FM-BK-4, FM-BK-5). */
class BookingHeadsTest {

    private static final Instant NOW = Instant.parse("2026-04-01T08:00:00.123456789Z");
    private static final KeyTypeRef REASONS = new KeyTypeRef(1, "Reasons");
    private static final long ACTIVE = 10;
    private static final long INACTIVE = 11;
    private static final long OF_ANOTHER_TYPE = 12;

    private final BookingTypeService bookingTypes = mock(BookingTypeService.class);
    private final BookingKeyService keys = mock(BookingKeyService.class);
    private final BookingHeads heads = new BookingHeads(bookingTypes, keys, Clock.fixed(NOW, ZoneOffset.UTC));

    private void setup(@Nullable KeyTypeRef keyType, boolean required) {
        when(bookingTypes.setup(any())).thenReturn(new BookingTypeSetup(BookingType.SPOIL, keyType, required,
                keyType == null ? List.of() : List.of(new BookingTypeSetup.KeyChoice(ACTIVE, "Mould", "#000000",
                        null, true))));
        when(keys.findTags(any())).thenReturn(List.of());
        when(keys.findTags(List.of(INACTIVE))).thenReturn(List.of(tag(INACTIVE, REASONS)));
        when(keys.findTags(List.of(OF_ANOTHER_TYPE))).thenReturn(List.of(tag(OF_ANOTHER_TYPE,
                new KeyTypeRef(2, "Others"))));
    }

    private static KeyTag tag(long id, KeyTypeRef type) {
        return new KeyTag(id, "Key", "#000000", false, type, KeyUsage.BOOKING);
    }

    private static BookingHead head(@Nullable Long keyId, @Nullable Instant occurredAt) {
        return new BookingHead(keyId, occurredAt, null, BookingSource.WEB);
    }

    private List<String> violations(BookingHead head) {
        List<FieldViolation> violations = new ArrayList<>();
        heads.check(BookingType.SPOIL, head, violations);
        return violations.stream().map(violation -> violation.field() + ":" + violation.code()).toList();
    }

    @Test // FM-BK-4: required means the booking carries a key itself; the default key is only proposed
    void requiredKey_mustBeGiven() {
        setup(REASONS, true);

        assertThat(violations(head(null, null))).containsExactly("keyId:REQUIRED");
        assertThat(violations(head(ACTIVE, null))).isEmpty();
        assertThat(heads.proposedKey(BookingType.SPOIL, head(null, null))).contains(ACTIVE);
        assertThat(heads.proposedKey(BookingType.SPOIL, head(INACTIVE, null))).contains(INACTIVE);
    }

    @Test // FM-BK-4: an active key of the key type of the booking type
    void givenKey_mustBeActiveAndOfTheKeyType() {
        setup(REASONS, false);

        assertThat(violations(head(null, null))).isEmpty();
        assertThat(violations(head(INACTIVE, null))).containsExactly("keyId:REFERENCE_INACTIVE");
        assertThat(violations(head(OF_ANOTHER_TYPE, null))).containsExactly("keyId:UNKNOWN_ID");
        assertThat(violations(head(99L, null))).containsExactly("keyId:UNKNOWN_ID");
    }

    @Test // FM-BK-4: a booking type without key type takes no key
    void withoutKeyType_noKeyIsAccepted() {
        setup(null, false);

        assertThat(violations(head(null, null))).isEmpty();
        assertThat(violations(head(INACTIVE, null))).containsExactly("keyId:UNKNOWN_ID");
        assertThat(heads.proposedKey(BookingType.SPOIL, head(null, null))).isEmpty();
    }

    private List<String> previewViolations(BookingHead head) {
        List<FieldViolation> violations = new ArrayList<>();
        heads.preview(BookingType.SPOIL, head, violations);
        return violations.stream().map(violation -> violation.field() + ":" + violation.code()).toList();
    }

    @Test // FM-BK-4, FM-BK-5, API-STOCK: a preview shows a missing key, and refuses a wrong one or a time to come
    void preview_onlyLetsTheKeyBeMissing() {
        setup(REASONS, true);
        KeyTag proposed = tag(ACTIVE, REASONS);
        when(keys.findTags(List.of(ACTIVE))).thenReturn(List.of(proposed));

        PreviewHead head = heads.preview(BookingType.SPOIL, head(null, NOW.minusSeconds(60)), new ArrayList<>());

        assertThat(head).isEqualTo(new PreviewHead(NOW.minusSeconds(60), proposed, true));
        assertThat(previewViolations(head(null, null))).isEmpty();
        assertThat(previewViolations(head(INACTIVE, null))).containsExactly("keyId:REFERENCE_INACTIVE");
        assertThat(previewViolations(head(99L, NOW.plusSeconds(3600))))
                .containsExactly("keyId:UNKNOWN_ID", "occurredAt:DATE_IN_FUTURE");
    }

    @Test // FM-BK-5: now by default, in the precision that is stored; the past is fine, a clock 5 minutes fast is now
    void time_isNeverInTheFuture() {
        setup(REASONS, false);
        Instant past = Instant.parse("2020-01-01T00:00:00Z");

        assertThat(heads.occurredAt(head(null, null), new ArrayList<>()))
                .isEqualTo(Instant.parse("2026-04-01T08:00:00.123456Z"));
        assertThat(heads.occurredAt(head(null, past), new ArrayList<>())).isEqualTo(past);
        assertThat(violations(head(null, past))).isEmpty();
        Instant latest = Instant.parse("2026-04-01T08:05:00.123456Z");
        assertThat(heads.occurredAt(head(null, latest), new ArrayList<>()))
                .isEqualTo(Instant.parse("2026-04-01T08:00:00.123456Z"));
        assertThat(violations(head(null, latest))).isEmpty();
        assertThat(violations(head(null, latest.plusNanos(1000)))).containsExactly("occurredAt:DATE_IN_FUTURE");
    }
}
