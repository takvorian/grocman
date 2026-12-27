package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.NameCandidates.NameCandidate;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What names of scripts may have meant (API-SCRIPT-2). */
@IntegrationTest
class RecordNamesIT {

    @Autowired
    private RecordNames names;

    @Autowired
    private StoreService stores;

    @Test // API-SCRIPT-2: the closest names first, at most ten, never an inactive record
    void candidates_areTheClosestActiveNames() {
        String mark = "Shop " + UUID.randomUUID();
        IntStream.range(0, 12).forEach(index -> stores.create(new StoreDraft(mark + " " + "x".repeat(20 - index),
                null, "#336699", null, true)));
        stores.create(new StoreDraft(mark + "!", null, "#336699", null, false));

        assertThatThrownBy(() -> names.resolve(List.of(new RecordName(RecordKind.STORE, "storeName", mark))))
                .isInstanceOfSatisfying(NamesNotResolvedException.class, refused ->
                        assertThat(refused.getCandidates().getFirst().records()).extracting(NameCandidate::name)
                                .containsExactlyElementsOf(IntStream.range(0, 10)
                                        .mapToObj(index -> mark + " " + "x".repeat(9 + index)).toList()));
    }

    @Test // API-SCRIPT-2: scripts name products, units, locations and stores
    void otherKindsOfRecords_areNotNamed() {
        assertThatIllegalArgumentException().isThrownBy(() -> names.resolve(List.of(
                new RecordName(RecordKind.STATE, "stateName", "any"))));
    }
}
