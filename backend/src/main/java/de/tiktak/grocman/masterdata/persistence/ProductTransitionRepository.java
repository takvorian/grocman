package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.ProductTransition;
import de.tiktak.grocman.masterdata.domain.StateAction;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductTransitionRepository extends JpaRepository<ProductTransition, Long>,
        JpaSpecificationExecutor<ProductTransition> {

    @Override
    @EntityGraph(attributePaths = {"product", "action", "fromState", "toState", "targetLocation"})
    Page<ProductTransition> findAll(Specification<ProductTransition> specification, Pageable pageable);

    List<ProductTransition> findByProductId(long productId);

    /** Those of the products for these actions, with everything but the product. */
    @EntityGraph(attributePaths = {"action", "fromState", "toState", "targetLocation"})
    List<ProductTransition> findByProductIdInAndActionIdIn(Collection<Long> productIds, Collection<Long> actionIds);

    /** The product of a transition, without loading the transition: its row is locked before that is read. */
    @Query("select t.product.id from ProductTransition t where t.id = :id")
    Optional<Long> findProductIdById(@Param("id") long id);

    /** Those of the products that have a transition for this action and from-state (0: fresh). */
    @Query("select t from ProductTransition t where t.product.id in :productIds and t.action.id = :actionId "
            + "and t.fromStateKey = :fromStateKey")
    List<ProductTransition> findByOrigin(@Param("productIds") Collection<Long> productIds,
            @Param("actionId") long actionId, @Param("fromStateKey") long fromStateKey);

    /**
     * What can be done with the products, by the state it starts from (FM-ST-3); without inactive actions and without
     * those that lead to an inactive state, both of which a state change refuses (D61).
     */
    @Query("select new de.tiktak.grocman.masterdata.domain.StateAction(t.product.id, t.fromState.id, a.id, a.name, "
            + "a.icon) from ProductTransition t join t.action a join t.toState target "
            + "where t.product.id in :productIds and a.active = true and target.active = true "
            + "order by a.normalizedName, t.id")
    List<StateAction> findActiveActions(@Param("productIds") Collection<Long> productIds);

    /** Transitions per action. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(t.action.id, count(t)) from ProductTransition t "
            + "where t.action.id in :ids group by t.action.id")
    List<UsageCount> countByActions(@Param("ids") Collection<Long> ids);

    /** Transitions per state, from or to it; the two states of a transition differ, so each counts it once. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(s.id, count(t)) from State s, "
            + "ProductTransition t where s.id in :ids and (t.fromState.id = s.id or t.toState.id = s.id) group by s.id")
    List<UsageCount> countByStates(@Param("ids") Collection<Long> ids);

    /** Transitions per target location. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(t.targetLocation.id, count(t)) "
            + "from ProductTransition t where t.targetLocation.id in :ids group by t.targetLocation.id")
    List<UsageCount> countByLocations(@Param("ids") Collection<Long> ids);
}
