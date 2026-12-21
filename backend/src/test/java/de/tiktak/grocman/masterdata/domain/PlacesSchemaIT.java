package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.DatabaseConstraints;
import de.tiktak.grocman.masterdata.persistence.ActionRepository;
import de.tiktak.grocman.masterdata.persistence.LocationRepository;
import de.tiktak.grocman.masterdata.persistence.ProductGroupRepository;
import de.tiktak.grocman.masterdata.persistence.StateRepository;
import de.tiktak.grocman.masterdata.persistence.StoreProductGroupOrderRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FM conventions: uniqueness and foreign keys of locations, stores, product groups, their order, states and actions
 * are enforced by the database itself, not only by the services' checks (on H2, MariaDB and PostgreSQL).
 */
@IntegrationTest
@Import(TestRecordUses.class)
class PlacesSchemaIT {

    @Autowired
    private LocationRepository locations;

    @Autowired
    private StoreRepository stores;

    @Autowired
    private ProductGroupRepository groups;

    @Autowired
    private StoreProductGroupOrderRepository groupOrders;

    @Autowired
    private StateRepository states;

    @Autowired
    private ActionRepository actions;

    @Autowired
    private TransactionTemplate transaction;

    private static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID();
    }

    @Test // D11: two locations with names of the same comparison key
    void locationNames_areUniqueInTheDatabase() {
        String name = unique("Cellar");
        transaction.executeWithoutResult(status -> locations.saveAndFlush(new Location(
                new LocationDraft(name, null, LocationType.NORMAL, true), 1)));

        assertViolated("uk_location_normalized_name", status -> locations.saveAndFlush(new Location(
                new LocationDraft(name.toUpperCase(), null, LocationType.FREEZER, true), 2)));
    }

    @Test // D11: stores, product groups, states and actions likewise
    void otherNames_areUniqueInTheDatabase() {
        String name = unique("Same");
        transaction.executeWithoutResult(status -> {
            stores.saveAndFlush(new Store(new StoreDraft(name, null, "#000000", null, true), 1));
            groups.saveAndFlush(new ProductGroup(new ProductGroupDraft(name, null, true), 1));
            states.saveAndFlush(new State(new StateDraft(name, "#000000", true)));
            actions.saveAndFlush(new Action(name, ActionIcon.OTHER, null, true));
        });

        assertViolated("uk_store_normalized_name", status -> stores.saveAndFlush(new Store(
                new StoreDraft(name, null, "#000000", null, true), 2)));
        assertViolated("uk_product_group_normalized_name", status -> groups.saveAndFlush(new ProductGroup(
                new ProductGroupDraft(name, null, true), 2)));
        assertViolated("uk_state_normalized_name", status -> states.saveAndFlush(new State(
                new StateDraft(name, "#000000", true))));
        assertViolated("uk_action_normalized_name", status -> actions.saveAndFlush(new Action(name,
                ActionIcon.OTHER, null, true)));
    }

    @Test // FM-L-3: a product group has at most one position per store; FM-ST-1: a proposed state cannot vanish
    void positionsAndReferences_areEnforced() {
        Store store = transaction.execute(status -> stores.saveAndFlush(new Store(
                new StoreDraft(unique("Store"), null, "#000000", null, true), 1)));
        ProductGroup group = transaction.execute(status -> groups.saveAndFlush(new ProductGroup(
                new ProductGroupDraft(unique("Group"), null, true), 1)));
        State state = transaction.execute(status -> states.saveAndFlush(new State(
                new StateDraft(unique("State"), "#000000", true))));
        transaction.executeWithoutResult(status -> {
            groupOrders.saveAndFlush(new StoreProductGroupOrder(stores.getReferenceById(store.getId()),
                    groups.getReferenceById(group.getId()), 1));
            actions.saveAndFlush(new Action(unique("Action"), ActionIcon.COOK,
                    states.getReferenceById(state.getId()), true));
        });

        assertViolated("uk_store_product_group_order", status -> groupOrders.saveAndFlush(new StoreProductGroupOrder(
                stores.getReferenceById(store.getId()), groups.getReferenceById(group.getId()), 2)));
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            states.delete(states.getReferenceById(state.getId()));
            states.flush();
        })).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            stores.delete(stores.getReferenceById(store.getId()));
            stores.flush();
        })).isInstanceOf(DataIntegrityViolationException.class);
    }

    private void assertViolated(String constraint, Consumer<Object> change) {
        assertThatThrownBy(() -> transaction.executeWithoutResult(change::accept))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class,
                        rejected -> assertThat(DatabaseConstraints.isViolated(rejected, constraint)).isTrue());
    }
}
