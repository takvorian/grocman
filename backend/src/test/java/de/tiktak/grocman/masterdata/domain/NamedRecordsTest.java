package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.persistence.StateRepository;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** D11: a race that only the database's unique constraint catches gets the code of the check before it. */
class NamedRecordsTest {

    private static final String NAME_CONSTRAINT = "uk_state_normalized_name";

    private final StateRepository repository = mock(StateRepository.class);
    private final State state = new State(new StateDraft("thawed", "#000000", true));

    @Test
    void violatedNameConstraint_isNameNotUnique() {
        when(repository.saveAndFlush(any())).thenThrow(rejected("PUBLIC.UK_STATE_NORMALIZED_NAME_INDEX_4"));

        assertThatThrownBy(() -> NamedRecords.saveAndFlush(repository, state, NAME_CONSTRAINT))
                .isInstanceOfSatisfying(ConflictException.class,
                        conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.NAME_NOT_UNIQUE));
    }

    @Test
    void otherViolations_passThrough() {
        DataIntegrityViolationException other = rejected("fk_action_default_state");
        when(repository.saveAndFlush(any())).thenThrow(other);

        assertThatThrownBy(() -> NamedRecords.saveAndFlush(repository, state, NAME_CONSTRAINT)).isSameAs(other);
    }

    private static DataIntegrityViolationException rejected(String constraint) {
        return new DataIntegrityViolationException("rejected",
                new ConstraintViolationException("rejected", new SQLException("rejected"), constraint));
    }
}
