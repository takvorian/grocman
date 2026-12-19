package de.tiktak.grocman.keys.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/** FM-K-3: the use count of a key is the sum over all counters of other modules; without counters it is 0. */
class KeyUsagesTest {

    @Test
    void withoutCounters_everyKeyIsUnused() {
        KeyUsages usages = usages();

        assertThat(usages.count(List.of(1L, 2L))).isEqualTo(Map.of(1L, 0L, 2L, 0L));
        assertThat(usages.anyInUse(List.of(1L))).isFalse();
        assertThat(usages.count(List.of())).isEmpty();
    }

    @Test
    void counters_areSummedAndUnknownIdsIgnored() {
        KeyUsageCounter bookings = ids -> Map.of(1L, 3L, 99L, 7L);
        KeyUsageCounter products = ids -> Map.of(1L, 2L, 2L, 1L);
        KeyUsages usages = usages(bookings, products);

        assertThat(usages.count(List.of(1L, 2L, 3L))).isEqualTo(Map.of(1L, 5L, 2L, 1L, 3L, 0L));
        assertThat(usages.anyInUse(List.of(3L))).isFalse();
        assertThat(usages.anyInUse(List.of(3L, 2L))).isTrue();
    }

    private static KeyUsages usages(KeyUsageCounter... counters) {
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        for (int index = 0; index < counters.length; index++) {
            beans.registerSingleton("counter" + index, counters[index]);
        }
        return new KeyUsages(beans.getBeanProvider(KeyUsageCounter.class));
    }
}
