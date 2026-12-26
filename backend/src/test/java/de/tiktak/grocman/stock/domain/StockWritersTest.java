package de.tiktak.grocman.stock.domain;

import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.nameMatching;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import de.tiktak.grocman.stock.persistence.StockTransactionRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** FM-S-2, FM-BK-2: stock changes only through the ledger; note, container type and tare through the details. */
class StockWritersTest {

    private static final JavaClasses STOCK = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("de.tiktak.grocman.stock");
    private static final String WRITES = "(save|delete|flush).*";

    private static ArchRule onlyWrittenBy(Class<?> repository, Class<?>... writers) {
        String[] names = Arrays.stream(writers).map(Class::getName).toArray(String[]::new);
        return noClasses().that().doNotHaveFullyQualifiedName(names[0])
                .and().doNotHaveFullyQualifiedName(names[names.length - 1])
                .should().callMethodWhere(target(nameMatching(WRITES))
                        .and(target(owner(assignableTo(repository)))));
    }

    @Test // FM-S-2
    void entries_areSavedOnlyByTheLedgerAndTheDetails() {
        onlyWrittenBy(StockEntryRepository.class, StockLedger.class, StockEntryDetails.class).check(STOCK);
    }

    @Test // FM-BK-2
    void transactionsAndRows_areSavedOnlyByTheLedger() {
        onlyWrittenBy(StockTransactionRepository.class, StockLedger.class).check(STOCK);
        onlyWrittenBy(StockBookingRepository.class, StockLedger.class).check(STOCK);
    }

    @Test // FM-S-2: a managed entity is written without save as well, so the setters are closed too
    void changesOfManagedEntities_areMadeOnlyByTheirWriter() {
        noClasses().that().doNotHaveFullyQualifiedName(StockLedger.class.getName())
                .should().callMethod(StockEntry.class, "apply", EntryContent.class, Instant.class)
                .orShould().callMethod(StockTransaction.class, "markReversedBy", StockTransaction.class)
                .orShould().callConstructor(StockEntry.class, NewStockEntry.class).check(STOCK);
        noClasses().that().doNotHaveFullyQualifiedName(StockEntryDetails.class.getName())
                .should().callMethodWhere(target(nameMatching("changeDetails"))).check(STOCK);
        noClasses().should().callMethodWhere(target(nameMatching("persist|merge|remove"))
                .and(target(owner(assignableTo(EntityManager.class))))).check(STOCK);
    }

    @Test // the rule itself: it sees the writes of the ledger
    void rule_detectsAWriter() {
        assertThatThrownBy(() -> onlyWrittenBy(StockEntryRepository.class,
                StockEntryDetails.class).check(STOCK)).isInstanceOf(AssertionError.class)
                .hasMessageContaining(StockLedger.class.getSimpleName());
    }
}
