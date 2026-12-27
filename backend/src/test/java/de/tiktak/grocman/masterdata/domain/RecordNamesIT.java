package de.tiktak.grocman.masterdata.domain;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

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

    /** Letters from a to p only: one word that no other record has. */
    private static String word() {
        return UUID.randomUUID().toString().replace("-", "").chars()
                .mapToObj(digit -> String.valueOf((char) ('a' + Character.digit(digit, 16)))).collect(joining());
    }

    private void store(String name, boolean active) {
        stores.create(new StoreDraft(name, null, "#336699", null, active));
    }

    private List<String> candidates(String name) {
        try {
            names.resolve(List.of(new RecordName(RecordKind.STORE, "storeName", name)));
        } catch (NamesNotResolvedException refused) {
            return refused.getCandidates().getFirst().records().stream().map(NameCandidate::name).toList();
        }
        throw new AssertionError(name + " names a store");
    }

    @Test // API-SCRIPT-2: the closest names first, at most ten, never an inactive record
    void candidates_areTheClosestActiveNames() {
        String word = word();
        String added = "qrstuvwxyzyxwv";
        IntStream.iterate(added.length(), length -> length > 2, length -> length - 1)
                .forEach(length -> store(word + " " + added.substring(0, length), true));
        store(word + "!", false);

        assertThat(candidates(word)).containsExactlyElementsOf(IntStream.range(3, 13)
                .mapToObj(length -> word + " " + added.substring(0, length)).toList());
    }

    @Test // API-SCRIPT-2: a letter left out, words run together the other way round
    void candidates_areFoundInSpiteOfATypo() {
        String word = word();
        store("Haferflocken" + word, true);
        store("Natur" + word, true);

        assertThat(candidates("Haferfloken" + word)).startsWith("Haferflocken" + word);
        assertThat(candidates(word + " natur")).startsWith("Natur" + word);
    }

    @Test // API-SCRIPT-2: one letter is in every name and says nothing about any
    void oneLetter_hasNoCandidates() {
        store("p" + word(), true);

        assertThat(candidates("p")).isEmpty();
    }

    @Test // API-SCRIPT-2: scripts name products, units, locations and stores
    void otherKindsOfRecords_areNotNamed() {
        assertThatIllegalArgumentException().isThrownBy(() -> names.resolve(List.of(
                new RecordName(RecordKind.STATE, "stateName", "any"))));
    }
}
