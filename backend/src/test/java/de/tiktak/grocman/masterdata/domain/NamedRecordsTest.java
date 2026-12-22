package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.persistence.StateRepository;
import java.sql.SQLException;
import java.util.List;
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
                        conflict -> {
                            assertThat(conflict.getCode()).isEqualTo(ErrorCodes.NAME_NOT_UNIQUE);
                            assertThat(conflict.getFieldViolations()).containsExactly(
                                    new FieldViolation(NamedRecords.NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE));
                        });
    }

    @Test
    void otherViolations_passThrough() {
        DataIntegrityViolationException other = rejected("fk_action_default_state");
        when(repository.saveAndFlush(any())).thenThrow(other);

        assertThatThrownBy(() -> NamedRecords.saveAndFlush(repository, state, NAME_CONSTRAINT)).isSameAs(other);
    }

    // FM-L-1, FM-L-2, FM-L-3, FM-ST-1: a foreign key that stops a deletion the counts missed gives the record's code
    @Test
    void refusedDeletion_isTheRecordsInUseCode() {
        for (String code : List.of(ErrorCodes.LOCATION_IN_USE, ErrorCodes.STORE_IN_USE, ErrorCodes.PRODUCT_GROUP_IN_USE,
                ErrorCodes.STATE_IN_USE, ErrorCodes.ACTION_IN_USE)) {
            StateRepository refusing = mock(StateRepository.class);
            doThrow(rejected("fk_action_default_state")).when(refusing).flush();

            assertThatThrownBy(() -> NamedRecords.deleteAndFlush(refusing, state, code))
                    .isInstanceOfSatisfying(ConflictException.class,
                            conflict -> assertThat(conflict.getCode()).isEqualTo(code));
            verify(refusing).delete(state);
        }
    }

    @Test // FM-L-3: a position in a store's order saved meanwhile is no use of the record: retry, do not deactivate
    void deletionRefusedByAnOrderRow_isConcurrentModification() {
        for (String constraint : List.of("fk_store_product_group_order_group", "fk_store_product_group_order_store",
                "PUBLIC.FK_STORE_PRODUCT_GROUP_ORDER_GROUP")) {
            StateRepository refusing = mock(StateRepository.class);
            doThrow(rejected(constraint)).when(refusing).flush();

            assertThatThrownBy(() -> NamedRecords.deleteAndFlush(refusing, state, ErrorCodes.PRODUCT_GROUP_IN_USE))
                    .isInstanceOfSatisfying(ConflictException.class,
                            conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION));
        }
    }

    @Test // an unknown constraint may be a real use
    void deletionRefusedByAnUnknownConstraint_isInUse() {
        doThrow(new DataIntegrityViolationException("rejected")).when(repository).flush();

        assertThatThrownBy(() -> NamedRecords.deleteAndFlush(repository, state, ErrorCodes.STATE_IN_USE))
                .isInstanceOfSatisfying(ConflictException.class,
                        conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.STATE_IN_USE));
    }

    @Test
    void acceptedDeletion_isFlushed() {
        NamedRecords.deleteAndFlush(repository, state, ErrorCodes.STATE_IN_USE);

        verify(repository).delete(state);
        verify(repository).flush();
    }

    private static DataIntegrityViolationException rejected(String constraint) {
        return new DataIntegrityViolationException("rejected",
                new ConstraintViolationException("rejected", new SQLException("rejected"), constraint));
    }
}
