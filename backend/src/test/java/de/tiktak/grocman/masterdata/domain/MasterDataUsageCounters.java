package de.tiktak.grocman.masterdata.domain;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.context.annotation.Import;

/**
 * Adds both test usage counters. Every integration test of units and container types uses this one annotation, so
 * that they share one application context.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import({TestUnitUsageCounter.class, TestContainerTypeUsageCounter.class})
public @interface MasterDataUsageCounters {
}
