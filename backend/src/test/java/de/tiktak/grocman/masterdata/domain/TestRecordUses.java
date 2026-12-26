package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Stands in for the use counters of later modules (products M1, stock M2, transitions M1-B4): tests add it with
 * {@code @Import(TestRecordUses.class)} and mark records as used with {@link #use}; unmarked records are unused.
 * Uses this module counts itself are reported by the real counters. Every master data integration test imports it, so
 * they share one application context.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestRecordUses {

    private static final Map<RecordUse, Map<Long, Long>> USES = new EnumMap<>(RecordUse.class);

    static {
        for (RecordUse use : RecordUse.values()) {
            USES.put(use, new ConcurrentHashMap<>());
        }
    }

    /** Marks the record as used {@code count} times in the way {@code use} names. */
    public static void use(RecordUse use, long id, long count) {
        USES.get(use).put(id, count);
    }

    @Bean
    RecordUseCounter testUnitOther() {
        return counter(RecordUse.UNIT_OTHER);
    }

    @Bean
    RecordUseCounter testContainerTypeOther() {
        return counter(RecordUse.CONTAINER_TYPE_OTHER);
    }

    @Bean
    RecordUseCounter testProductStockEntries() {
        return counter(RecordUse.PRODUCT_STOCK_ENTRIES);
    }

    @Bean
    RecordUseCounter testLocationStockEntries() {
        return counter(RecordUse.LOCATION_STOCK_ENTRIES);
    }

    @Bean
    RecordUseCounter testLocationConsumeForProducts() {
        return counter(RecordUse.LOCATION_CONSUME_FOR_PRODUCTS);
    }

    @Bean
    RecordUseCounter testLocationOther() {
        return counter(RecordUse.LOCATION_OTHER);
    }

    @Bean
    RecordUseCounter testStoreProducts() {
        return counter(RecordUse.STORE_PRODUCTS);
    }

    @Bean
    RecordUseCounter testProductGroupProducts() {
        return counter(RecordUse.PRODUCT_GROUP_PRODUCTS);
    }

    @Bean
    RecordUseCounter testStateTransitions() {
        return counter(RecordUse.STATE_TRANSITIONS);
    }

    @Bean
    RecordUseCounter testActionTransitions() {
        return counter(RecordUse.ACTION_TRANSITIONS);
    }

    private static RecordUseCounter counter(RecordUse use) {
        return new RecordUseCounter() {
            @Override
            public RecordUse use() {
                return use;
            }

            @Override
            public Map<Long, Long> countUses(Collection<Long> ids) {
                Map<Long, Long> result = new ConcurrentHashMap<>();
                ids.forEach(id -> {
                    Long count = USES.get(use).get(id);
                    if (count != null) {
                        result.put(id, count);
                    }
                });
                return result;
            }
        };
    }
}
