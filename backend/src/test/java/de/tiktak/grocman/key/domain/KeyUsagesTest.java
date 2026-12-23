package de.tiktak.grocman.key.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.dao.DataIntegrityViolationException;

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
        KeyUsageCounter bookings = counter(Map.of(1L, 3L, 99L, 7L), "fk_booking_key");
        KeyUsageCounter products = counter(Map.of(1L, 2L, 2L, 1L), "fk_product_key");
        KeyUsages usages = usages(bookings, products);

        assertThat(usages.count(List.of(1L, 2L, 3L))).isEqualTo(Map.of(1L, 5L, 2L, 1L, 3L, 0L));
        assertThat(usages.anyInUse(List.of(3L))).isFalse();
        assertThat(usages.anyInUse(List.of(3L, 2L))).isTrue();
    }

    @Test // FM-K-3: a deletion refused by a foreign key a counter names is "in use"; anything else is passed on
    void refusedDeletion_isInUse() {
        KeyUsages usages = usages(counter(Map.of(), "fk_booking_key"), counter(Map.of(), "fk_product_key"));

        assertThatThrownBy(() -> usages.deleteUnused(refusedBy("fk_product_key"), ErrorCodes.KEY_IN_USE))
                .isInstanceOfSatisfying(ConflictException.class,
                        conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.KEY_IN_USE));
        assertThatThrownBy(() -> usages.deleteUnused(refusedBy("fk_product_key_other"), ErrorCodes.KEY_IN_USE))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static Runnable refusedBy(String foreignKey) {
        return () -> {
            throw new DataIntegrityViolationException("refused", new ConstraintViolationException("refused",
                    new SQLException("refused", "23503"), foreignKey));
        };
    }

    private static KeyUsageCounter counter(Map<Long, Long> uses, String foreignKey) {
        return new KeyUsageCounter() {
            @Override
            public Map<Long, Long> countUses(Collection<Long> keyIds) {
                return uses;
            }

            @Override
            public Set<String> foreignKeys() {
                return Set.of(foreignKey);
            }
        };
    }

    private static KeyUsages usages(KeyUsageCounter... counters) {
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        for (int index = 0; index < counters.length; index++) {
            beans.registerSingleton("counter" + index, counters[index]);
        }
        return new KeyUsages(beans.getBeanProvider(KeyUsageCounter.class));
    }
}
