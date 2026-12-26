package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.jspecify.annotations.Nullable;

/**
 * Which action turns which state of a product into which other one (FM-ST-1, W09.2). The product never changes.
 *
 * <p>There is at most one transition per product, action and from-state. "Fresh" is an empty from-state, and unique
 * constraints do not compare empty values; therefore {@code fromStateKey} repeats the id of the from-state with
 * {@value #FRESH_KEY} for fresh, and the constraint covers that column. Only {@link #store} sets the two.
 */
@Entity
public class ProductTransition extends BaseEntity {

    /** Decimal places of a factor ({@code DECIMAL(18,6)}). */
    private static final int FACTOR_SCALE = 6;
    private static final int FACTOR_PRECISION = 18;
    private static final int DUE_MODE_LENGTH = 20;
    /** No state has this id: sequences start at 1. */
    private static final long FRESH_KEY = 0;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "action_id", nullable = false)
    private Action action;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_state_id")
    private @Nullable State fromState;

    @Column(nullable = false)
    private long fromStateKey;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_state_id", nullable = false)
    private State toState;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = DUE_MODE_LENGTH)
    private TransitionDueMode dueMode;

    private @Nullable Integer dueDays;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_location_id")
    private @Nullable Location targetLocation;

    @Column(nullable = false, precision = FACTOR_PRECISION, scale = FACTOR_SCALE)
    private BigDecimal yieldFactor;

    protected ProductTransition() {
    }

    /** A new transition; the draft and its references have been checked. */
    ProductTransition(Product product, TransitionDraft draft, TransitionReferences references) {
        this.product = product;
        store(draft, references);
    }

    /** Replaces everything but the product. */
    void change(TransitionDraft draft, TransitionReferences references) {
        store(draft, references);
    }

    private void store(TransitionDraft draft, TransitionReferences references) {
        action = references.action();
        fromState = references.fromState();
        fromStateKey = keyOf(draft.fromStateId());
        toState = references.toState();
        dueMode = draft.dueMode();
        dueDays = draft.dueDays();
        targetLocation = references.targetLocation();
        yieldFactor = draft.yieldFactor().setScale(FACTOR_SCALE, RoundingMode.UNNECESSARY);
    }

    /** What stands for the from-state in the unique constraint. */
    static long keyOf(@Nullable Long fromStateId) {
        return fromStateId == null ? FRESH_KEY : fromStateId;
    }

    /** What a user would enter for this transition. */
    TransitionDraft toDraft() {
        return new TransitionDraft(action.getId(), fromState == null ? null : fromState.getId(), toState.getId(),
                dueMode, dueDays, targetLocation == null ? null : targetLocation.getId(), yieldFactor);
    }

    public Product getProduct() {
        return product;
    }

    public Action getAction() {
        return action;
    }

    public @Nullable State getFromState() {
        return fromState;
    }

    public State getToState() {
        return toState;
    }

    public TransitionDueMode getDueMode() {
        return dueMode;
    }

    public @Nullable Integer getDueDays() {
        return dueDays;
    }

    public @Nullable Location getTargetLocation() {
        return targetLocation;
    }

    public BigDecimal getYieldFactor() {
        return yieldFactor;
    }
}
