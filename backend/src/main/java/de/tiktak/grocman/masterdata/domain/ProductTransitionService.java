package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ActionRepository;
import de.tiktak.grocman.masterdata.persistence.LocationRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.ProductTransitionRepository;
import de.tiktak.grocman.masterdata.persistence.ProductTransitionSpecifications;
import de.tiktak.grocman.masterdata.persistence.StateRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * State transitions per product (FM-ST-1, W09.2, W09.3): maintained here, carried out by stock bookings (FM-ST-2).
 *
 * <p>Rules: the two states differ; {@code REPLACE} and {@code EARLIEST} need due days, {@code KEEP} has none; an
 * action, state or location chosen anew is active, one the transition has already may be inactive; a transition is
 * added only to an active product. Every product can have transitions: a cooked dish is frozen and thawed like
 * anything else, and one that never expires (D35) may well expire in another state (dried chickpeas once soaked).
 *
 * <p>Changes lock the product: it is not deleted meanwhile, and two transitions for the same action and from-state are
 * noticed by the check. They run in {@code READ_COMMITTED}, so that the check shows what was committed while waiting
 * ({@link ReadCommitted}).
 */
@Service
public class ProductTransitionService {

    /** Most products one transition is copied to at once (W09.3). */
    public static final int MAX_COPIES = 500;

    static final String PRODUCT_FIELD = "productId";
    static final String PRODUCTS_FIELD = "productIds";
    static final String ACTION_FIELD = "actionId";
    static final String FROM_STATE_FIELD = "fromStateId";
    static final String TO_STATE_FIELD = "toStateId";
    static final String DUE_DAYS_FIELD = "dueDays";
    static final String LOCATION_FIELD = "targetLocationId";
    static final String ORIGIN_CONSTRAINT = "uk_product_transition_origin";
    /** The foreign keys to everything a transition refers to but its product, which is locked. */
    static final List<String> REFERENCE_FOREIGN_KEYS = List.of("fk_product_transition_action",
            "fk_product_transition_from_state", "fk_product_transition_to_state", "fk_product_transition_location");
    /** Names sort by comparison key (D11). */
    private static final Map<String, String> SORT_ALIASES = Map.of(
            "product", "product.normalizedName",
            "action", "action.normalizedName",
            "fromState", "fromState.normalizedName",
            "toState", "toState.normalizedName",
            "targetLocation", "targetLocation.normalizedName");

    private final ProductTransitionRepository transitions;
    private final ProductRepository products;
    private final ActionRepository actions;
    private final StateRepository states;
    private final LocationRepository locations;

    ProductTransitionService(ProductTransitionRepository transitions, ProductRepository products,
            ActionRepository actions, StateRepository states, LocationRepository locations) {
        this.transitions = transitions;
        this.products = products;
        this.actions = actions;
        this.states = states;
        this.locations = locations;
    }

    /** One page of transitions; those without a value of the sort property come last. */
    @Transactional(readOnly = true)
    public Page<TransitionView> list(TransitionFilter filter, Pageable pageable) {
        return transitions.findAll(ProductTransitionSpecifications.matching(filter),
                SortAliases.replaceNullsLast(pageable, SORT_ALIASES)).map(TransitionView::of);
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the transition does not exist */
    @Transactional(readOnly = true)
    public TransitionView get(long id) {
        return TransitionView.of(find(id));
    }

    /**
     * The transitions of the products that start with one of the actions, from any state, with what a booking needs of
     * them (FM-ST-3); inactive actions included. One query, in the transaction of the caller.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ProductTransition> findForActions(Set<Long> productIds, Set<Long> actionIds) {
        return transitions.findByProductIdInAndActionIdIn(productIds, actionIds);
    }

    /**
     * Adds a transition to a product.
     *
     * @throws ValidationException 400 with every violated rule
     * @throws ConflictException 409 {@code TRANSITION_EXISTS} when the product has one for this action and from-state,
     *     {@code CONCURRENT_MODIFICATION} when a record it refers to was deleted meanwhile
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransitionView create(long productId, TransitionDraft draft) {
        Map<Long, Product> locked = lock(List.of(productId));
        List<FieldViolation> violations = new ArrayList<>();
        checkProduct(PRODUCT_FIELD, locked.get(productId), violations);
        TransitionReferences found = check(draft, null, violations);
        requireFree(productId, draft, null);
        return TransitionView.of(save(List.of(new ProductTransition(locked.get(productId), draft, found))).getFirst());
    }

    /**
     * Replaces everything but the product.
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the transition does not exist
     * @throws ValidationException 400 with every violated rule
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}, or as for {@link #create}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransitionView update(long id, long version, TransitionDraft draft) {
        long productId = transitions.findProductIdById(id).orElseThrow(NamedRecords::notFound);
        lock(List.of(productId));
        ProductTransition transition = find(id);
        OptimisticLocking.verify(version, transition);
        TransitionReferences found = check(draft, transition, new ArrayList<>());
        requireFree(productId, draft, id);
        transition.change(draft, found);
        return TransitionView.of(save(List.of(transition)).getFirst());
    }

    /**
     * Copies a transition to other products, to all of them or to none (W09.3).
     *
     * @param productIds violations are reported on {@code productIds[i]}, those of the transition itself (it refers to
     *     an inactive record, which cannot be chosen anew) on its own fields
     * @return the new transitions in the order of {@code productIds}
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the transition does not exist
     * @throws ValidationException 400 with every violated rule, {@code TRANSITION_EXISTS} included
     * @throws ConflictException 409 {@code TRANSITION_EXISTS} when that is all that is wrong, with every product
     *     concerned; {@code CONCURRENT_MODIFICATION} when a record was deleted meanwhile
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<TransitionView> copy(long id, List<Long> productIds) {
        Map<Long, Product> locked = lock(productIds);
        TransitionDraft draft = find(id).toDraft();
        List<FieldViolation> violations = new ArrayList<>();
        checkTargets(productIds, locked, violations);
        TransitionReferences found = references(draft, null, violations);
        List<FieldViolation> taken = taken(productIds, draft);
        if (!violations.isEmpty()) {
            violations.addAll(taken);
            throw new ValidationException(violations);
        }
        if (!taken.isEmpty()) {
            throw ConflictException.onFields(ErrorCodes.TRANSITION_EXISTS, taken);
        }
        return save(productIds.stream().map(productId -> new ProductTransition(locked.get(productId), draft, found))
                .toList()).stream().map(TransitionView::of).toList();
    }

    /**
     * Deletes a transition; stock keeps the state it has.
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the transition does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public void delete(long id, long version) {
        ProductTransition transition = find(id);
        OptimisticLocking.verify(version, transition);
        transitions.delete(transition);
    }

    private ProductTransition find(long id) {
        return transitions.findById(id).orElseThrow(NamedRecords::notFound);
    }

    /** The existing ones of the products by id, locked in the order of their ids. */
    private Map<Long, Product> lock(Collection<Long> productIds) {
        ReadCommitted.require("Changing a state transition (FM-ST-1)");
        return products.findLockedByIdIn(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
    }

    private static void checkTargets(List<Long> productIds, Map<Long, Product> found,
            List<FieldViolation> violations) {
        Set<Long> seen = new HashSet<>();
        for (int index = 0; index < productIds.size(); index++) {
            Long productId = productIds.get(index);
            if (seen.add(productId)) {
                checkProduct(targetField(index), found.get(productId), violations);
            } else {
                violations.add(new FieldViolation(targetField(index), ErrorCodes.FIELD_DUPLICATE));
            }
        }
    }

    private static void checkProduct(String field, @Nullable Product product, List<FieldViolation> violations) {
        if (product == null) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_UNKNOWN_ID));
        } else if (!product.isActive()) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_REFERENCE_INACTIVE));
        }
    }

    /** Those of the products that have a transition for the action and from-state of the draft. */
    private List<FieldViolation> taken(List<Long> productIds, TransitionDraft draft) {
        Set<Long> owners = transitions.findByOrigin(productIds, draft.actionId(),
                        ProductTransition.keyOf(draft.fromStateId())).stream()
                .map(transition -> transition.getProduct().getId()).collect(Collectors.toSet());
        List<FieldViolation> taken = new ArrayList<>();
        for (int index = 0; index < productIds.size(); index++) {
            if (owners.contains(productIds.get(index))) {
                taken.add(new FieldViolation(targetField(index), ErrorCodes.FIELD_TRANSITION_EXISTS));
            }
        }
        return taken;
    }

    private static String targetField(int index) {
        return PRODUCTS_FIELD + "[" + index + "]";
    }

    /** Checks every rule but the uniqueness; those violated are reported together with the given ones. */
    private TransitionReferences check(TransitionDraft draft, @Nullable ProductTransition current,
            List<FieldViolation> violations) {
        TransitionReferences found = references(draft, current, violations);
        if (Objects.equals(draft.fromStateId(), draft.toStateId())) {
            violations.add(new FieldViolation(TO_STATE_FIELD, ErrorCodes.FIELD_STATE_UNCHANGED));
        }
        if (draft.dueMode() == TransitionDueMode.KEEP && draft.dueDays() != null) {
            violations.add(new FieldViolation(DUE_DAYS_FIELD, ErrorCodes.FIELD_DUE_DATE_KEPT));
        } else if (draft.dueMode() != TransitionDueMode.KEEP && draft.dueDays() == null) {
            violations.add(new FieldViolation(DUE_DAYS_FIELD, ErrorCodes.FIELD_NOT_NULL));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return found;
    }

    /** The records the draft names; the result is only usable when nothing was added to {@code violations}. */
    private TransitionReferences references(TransitionDraft draft, @Nullable ProductTransition current,
            List<FieldViolation> violations) {
        return new TransitionReferences(
                ProductReferenceFinder.find(ACTION_FIELD, draft.actionId(), actions, NamedRecord::isActive,
                        current == null ? null : current.getAction(), ErrorCodes.FIELD_UNKNOWN_ID, violations),
                ProductReferenceFinder.find(FROM_STATE_FIELD, draft.fromStateId(), states, NamedRecord::isActive,
                        current == null ? null : current.getFromState(), ErrorCodes.FIELD_UNKNOWN_ID, violations),
                ProductReferenceFinder.find(TO_STATE_FIELD, draft.toStateId(), states, NamedRecord::isActive,
                        current == null ? null : current.getToState(), ErrorCodes.FIELD_UNKNOWN_ID, violations),
                ProductReferenceFinder.find(LOCATION_FIELD, draft.targetLocationId(), locations,
                        NamedRecord::isActive, current == null ? null : current.getTargetLocation(),
                        ErrorCodes.FIELD_UNKNOWN_ID, violations));
    }

    private void requireFree(long productId, TransitionDraft draft, @Nullable Long ownId) {
        boolean taken = transitions.findByOrigin(List.of(productId), draft.actionId(),
                        ProductTransition.keyOf(draft.fromStateId())).stream()
                .anyMatch(other -> !other.getId().equals(ownId));
        if (taken) {
            throw exists();
        }
    }

    /** Saves; the locked products make the unique constraint a second line of defence only. */
    private List<ProductTransition> save(List<ProductTransition> changed) {
        return ReferenceDeletions.translate(() -> UniqueViolations.translate(
                () -> transitions.saveAllAndFlush(changed), ORIGIN_CONSTRAINT, ProductTransitionService::exists),
                REFERENCE_FOREIGN_KEYS);
    }

    private static ConflictException exists() {
        return ConflictException.onField(ACTION_FIELD, ErrorCodes.FIELD_TRANSITION_EXISTS);
    }
}
