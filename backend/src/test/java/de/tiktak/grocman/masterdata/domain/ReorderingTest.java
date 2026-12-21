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

    @Test
    void everyViolation_isReportedOnce() {
        List<RecordVersion> order = List.of(entry(1), entry(1), entry(1), entry(9));

        assertThatThrownBy(() -> Reordering.requireEveryOnce(FIELD, order, Set.of(1L, 2L)))
                .isInstanceOfSatisfying(ValidationException.class, rejected -> assertThat(rejected.getViolations())
                        .containsExactly(new FieldViolation(FIELD, ErrorCodes.FIELD_DUPLICATE),
                                new FieldViolation(FIELD + "[3].id", ErrorCodes.FIELD_UNKNOWN_ID),
                                new FieldViolation(FIELD, ErrorCodes.FIELD_ORDER_INCOMPLETE)));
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
