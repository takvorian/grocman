package de.tiktak.grocman.setting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Stream;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * M1-B0 (9), Q-NF-2: whatever way the database reports a concurrent change, the 409 names the entries written. Which way
 * it is depends on database and timing; the races themselves are in {@code SettingsIT}.
 */
class SettingRowsTest {

    private static final List<FieldViolation> WRITTEN = List.of(
            new FieldViolation("settings[1].version", ErrorCodes.FIELD_CONCURRENT_MODIFICATION));

    private final SettingRepository repository = mock(SettingRepository.class);

    static Stream<DataAccessException> concurrentChanges() {
        return Stream.of(rejected(ConstraintKind.UNIQUE), new DuplicateKeyException("duplicate"),
                new ObjectOptimisticLockingFailureException(Setting.class, 1L),
                new CannotAcquireLockException("deadlock", new SQLException("deadlock", "40001", 1213)),
                new PessimisticLockingFailureException("timeout", new SQLException("timeout", "HY000", 1205)));
    }

    @ParameterizedTest
    @MethodSource("concurrentChanges")
    void everyConcurrentChange_namesTheEntriesWritten(DataAccessException failure) {
        doThrow(failure).when(repository).flush();

        assertThatThrownBy(() -> SettingRows.flush(repository, WRITTEN))
                .hasCause(failure)
                .isInstanceOfSatisfying(ConflictException.class, conflict -> {
                    assertThat(conflict.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION);
                    assertThat(conflict.getFieldViolations()).isEqualTo(WRITTEN);
                });
    }

    @Test
    void otherRejections_arePassedOn() {
        DataAccessException failure = rejected(ConstraintKind.NOT_NULL);
        doThrow(failure).when(repository).flush();

        assertThatThrownBy(() -> SettingRows.flush(repository, WRITTEN)).isSameAs(failure);
    }

    private static DataAccessException rejected(ConstraintKind kind) {
        return new DataIntegrityViolationException("rejected", new ConstraintViolationException("rejected",
                new SQLException("rejected", "23000"), kind, "constraint"));
    }
}
