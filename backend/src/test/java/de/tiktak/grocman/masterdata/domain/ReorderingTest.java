package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** W08.1, W10.1, FM-L-3: a new order names every record exactly once. */
class ReorderingTest {

    private static final String FIELD = "records";

    @Test
    void completeList_passes() {
        Reordering.requireEveryOnce(FIELD, List.of(entry(2), entry(1)), Set.of(1L, 2L));
    }

    @Test // a record named twice is the client's mistake: 400 on the list
    void duplicate_isAFieldError() {
        assertThatThrownBy(() -> Reordering.requireEveryOnce(FIELD, List.of(entry(1), entry(9), entry(1)),
                Set.of(1L, 2L)))
                .isInstanceOfSatisfying(ValidationException.class, rejected -> assertThat(rejected.getViolations())
                        .containsExactly(new FieldViolation(FIELD, ErrorCodes.FIELD_DUPLICATE)));
    }

    @Test // a record missing (created meanwhile) or unknown (deleted meanwhile): only reloading helps
    void mismatch_isAConflict() {
        for (List<RecordVersion> order : List.of(List.of(entry(1)), List.of(entry(1), entry(2), entry(9)),
                List.of(entry(1), entry(9)))) {
            assertThatThrownBy(() -> Reordering.requireEveryOnce(FIELD, order, Set.of(1L, 2L)))
                    .isInstanceOfSatisfying(ConflictException.class,
                            conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.ORDER_MISMATCH));
        }
    }

    @Test // API-C-6: an entry without version cannot match a record
    void missingVersion_isAConflict() {
        State state = new State(new StateDraft("cooked", "#000000", true));

        assertThatThrownBy(() -> Reordering.verify(null, state))
                .isInstanceOfSatisfying(ConflictException.class,
                        conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION));
    }

    private static RecordVersion entry(long id) {
        return new RecordVersion(id, 0L);
    }
}
