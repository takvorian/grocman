package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.persistence.ProductGroupRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** FM-BC-2: the database side of the suggestions: active records only, units by their abbreviation. */
@IntegrationTest
class ActiveNamesIT {

    @Autowired
    private ProductGroupRepository groups;

    @Autowired
    private ProductGroupService groupService;

    @Autowired
    private UnitService units;

    @Test
    void onlyActiveRecords_areFound() {
        String name = "Suggested " + UUID.randomUUID();
        long active = groupService.create(new ProductGroupDraft(name, null, true)).id();
        long inactive = groupService.create(new ProductGroupDraft(name + " x", null, false)).id();

        assertThat(groups.findActiveNames()).contains(new RecordRef(active, name)).extracting(RecordRef::id)
                .doesNotContain(inactive);
    }

    @Test // D11: ignoring case
    void aUnit_isFoundByItsAbbreviation() {
        long gram = units.findShipped(ShippedUnit.GRAM).orElseThrow().id();

        assertThat(units.findByAbbreviation("G")).hasValueSatisfying(unit -> assertThat(unit.id()).isEqualTo(gram));
        assertThat(units.findByAbbreviation("no such unit")).isEmpty();
    }
}
