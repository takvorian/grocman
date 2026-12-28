package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.key.persistence.BookingKeyRepository;
import de.tiktak.grocman.key.persistence.KeyTypeRepository;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * FM-BK-4, D11: when only the database catches a race (the check before saving passed in both requests), the losing
 * request gets the same code as from the check. The race itself is exercised in {@code KeyTypesIT}.
 */
class KeyTypeServiceTest {

    private final KeyTypeRepository keyTypes = mock(KeyTypeRepository.class);
    private final KeyTypeService service = new KeyTypeService(keyTypes, mock(BookingKeyRepository.class),
            new KeyUsages(new DefaultListableBeanFactory().getBeanProvider(KeyUsageCounter.class)));

    @Test // FM-BK-4
    void bookingTypeRace_isBookingTypeAlreadyAssigned() {
        rejectSaveWith(UniqueConstraints.BOOKING_TYPE);

        assertThatThrownBy(() -> service.create(draft(List.of(BookingType.PRODUCE))))
                .isInstanceOfSatisfying(ConflictException.class, conflict -> assertThat(conflict.getCode())
                        .isEqualTo(ErrorCodes.BOOKING_TYPE_ALREADY_ASSIGNED));
    }

    @Test // D11
    void nameRace_isNameNotUnique() {
        rejectSaveWith("PUBLIC." + UniqueConstraints.KEY_TYPE_NAME.toUpperCase(Locale.ROOT) + "_INDEX_1");

        assertThatThrownBy(() -> service.create(draft(List.of())))
                .isInstanceOfSatisfying(ConflictException.class, conflict -> assertThat(conflict.getCode())
                        .isEqualTo(ErrorCodes.NAME_NOT_UNIQUE));
    }

    @Test
    void otherRejection_isPassedOn() {
        rejectSaveWith("fk_something_else");

        assertThatThrownBy(() -> service.create(draft(List.of()))).isInstanceOf(DataIntegrityViolationException.class);
    }

    private void rejectSaveWith(String constraint) {
        when(keyTypes.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("rejected",
                new ConstraintViolationException("rejected", new SQLException("rejected", "23505"), constraint)));
    }

    private static KeyTypeDraft draft(List<BookingType> bookingTypes) {
        return new KeyTypeDraft("Race", KeyUsage.BOOKING, false, bookingTypes);
    }
}
