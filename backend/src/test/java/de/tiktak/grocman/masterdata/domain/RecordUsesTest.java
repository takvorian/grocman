package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/** The extension point for uses of master records: counts per use, summed over every counter of the use's kind. */
class RecordUsesTest {

    @Test
    void countsAreSummedPerUseAndKind() {
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("first", counter(RecordUse.STATE_TRANSITIONS, Map.of(1L, 2L, 99L, 7L)));
        beans.registerSingleton("second", counter(RecordUse.STATE_TRANSITIONS, Map.of(1L, 3L)));
        beans.registerSingleton("stock", counter(RecordUse.STATE_STOCK_ENTRIES, Map.of(2L, 5L)));
        beans.registerSingleton("otherKind", counter(RecordUse.ACTION_TRANSITIONS, Map.of(1L, 100L)));
        RecordUses uses = new RecordUses(beans.getBeanProvider(RecordUseCounter.class));

        Map<Long, UseCounts> counts = uses.count(RecordKind.STATE, List.of(1L, 2L, 3L));

        assertThat(counts.get(1L).of(RecordUse.STATE_TRANSITIONS)).isEqualTo(5);
        assertThat(counts.get(1L).total()).isEqualTo(5);
        assertThat(counts.get(2L).of(RecordUse.STATE_STOCK_ENTRIES)).isEqualTo(5);
        assertThat(counts.get(3L).total()).isZero();
        assertThat(counts.get(3L).counts()).containsOnlyKeys(RecordUse.STATE_STOCK_ENTRIES, RecordUse.STATE_ACTIONS,
                RecordUse.STATE_TRANSITIONS, RecordUse.STATE_OTHER);
        assertThat(counts.get(3L).of(RecordUse.ACTION_TRANSITIONS)).isZero();
        assertThat(uses.count(RecordKind.STATE, List.of())).isEmpty();
    }

    private static RecordUseCounter counter(RecordUse use, Map<Long, Long> counts) {
        return new RecordUseCounter() {
            @Override
            public RecordUse use() {
                return use;
            }

            @Override
            public Map<Long, Long> countUses(Collection<Long> ids) {
                return counts;
            }
        };
    }
}
