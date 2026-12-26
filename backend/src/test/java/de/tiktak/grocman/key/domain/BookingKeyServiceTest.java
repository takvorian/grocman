package de.tiktak.grocman.key.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.persistence.BookingKeyRepository;
import de.tiktak.grocman.key.persistence.KeyTypeRepository;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * M1-B0 (4), D11: a name taken since the check gets the error of the check. The lock on the key type keeps two requests
 * of the application from getting that far, so there is no such race to run against a database.
 */
class BookingKeyServiceTest {

    private static final long TYPE_ID = 1L;
    private static final long KEY_ID = 2L;
    private static final KeyDraft DRAFT = new KeyDraft("Race", "#102030", false, true);

    private final KeyTypeRepository keyTypes = mock(KeyTypeRepository.class);
    private final BookingKeyRepository keys = mock(BookingKeyRepository.class);
    private final BookingKeyService service = new BookingKeyService(keyTypes, keys,
            new KeyUsages(new DefaultListableBeanFactory().getBeanProvider(KeyUsageCounter.class)));

    @BeforeEach
    void existingKey() {
        KeyType type = mock(KeyType.class);
        when(type.getId()).thenReturn(TYPE_ID);
        BookingKey key = new BookingKey(type, "Before", "#000000", 1);
        ReflectionTestUtils.setField(key, "id", KEY_ID);
        ReflectionTestUtils.setField(key, "version", 0L);
        when(keyTypes.findLockedById(TYPE_ID)).thenReturn(Optional.of(type));
        when(keys.findByIdAndKeyTypeId(KEY_ID, TYPE_ID)).thenReturn(Optional.of(key));
    }

    @Test // FM-K-1
    void createdKey_isNameNotUnique() {
        when(keys.saveAndFlush(any())).thenThrow(rejectedBy(UniqueConstraints.KEY_NAME));

        assertNameNotUnique(() -> service.create(TYPE_ID, DRAFT));
    }

    @Test // FM-K-1
    void renamedKey_isNameNotUnique() {
        when(keys.saveAndFlush(any())).thenThrow(rejectedBy(UniqueConstraints.KEY_NAME));

        assertNameNotUnique(() -> service.update(TYPE_ID, KEY_ID, 0, DRAFT));
    }

    @Test // the table's other unique constraint has nothing to do with the name
    void otherRejection_isPassedOn() {
        when(keys.saveAndFlush(any())).thenThrow(rejectedBy("uk_booking_key_shipped_key"));

        assertThatThrownBy(() -> service.create(TYPE_ID, DRAFT)).isInstanceOf(DataIntegrityViolationException.class);
    }

    private static void assertNameNotUnique(ThrowingCallable change) {
        assertThatThrownBy(change).isInstanceOfSatisfying(ConflictException.class, conflict -> {
            assertThat(conflict.getCode()).isEqualTo(ErrorCodes.NAME_NOT_UNIQUE);
            assertThat(conflict.getFieldViolations()).containsExactly(
                    new FieldViolation(BookingKeyService.NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        });
    }

    /** As H2 reports it: upper case, with schema and index suffix. */
    private static DataIntegrityViolationException rejectedBy(String constraint) {
        return new DataIntegrityViolationException("rejected", new ConstraintViolationException("rejected",
                new SQLException("rejected", "23505"), "PUBLIC." + constraint.toUpperCase(Locale.ROOT) + "_INDEX_1"));
    }
}
