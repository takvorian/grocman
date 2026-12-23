package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * What a user enters for a state transition, without its product (FM-ST-1, W09.2).
 *
 * @param fromStateId {@code null}: fresh, that is without a state
 * @param dueDays needed for {@code REPLACE} and {@code EARLIEST}, absent for {@code KEEP}
 * @param targetLocationId {@code null}: the location stays
 */
public record TransitionDraft(long actionId, @Nullable Long fromStateId, long toStateId, TransitionDueMode dueMode,
        @Nullable Integer dueDays, @Nullable Long targetLocationId, BigDecimal yieldFactor) {
}
