package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.persistence.ContainerTypeRepository;
import de.tiktak.grocman.masterdata.persistence.ShippedDataRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The shipped units in the shared test database (installation language English), the resolution over them and the
 * database constraints of units, conversions and container types on H2, MariaDB and PostgreSQL.
 */
@IntegrationTest
@MasterDataUsageCounters
class ShippedUnitsIT {

    private static final int PARALLEL_STARTS = 8;
    private static final int INSTALLATION_ROUNDS = 3;

    @Autowired
    private UnitRepository units;

    @Autowired
    private UnitConversionRepository conversions;

    @Autowired
    private ContainerTypeRepository containerTypes;

    @Autowired
    private ShippedDataRepository shippedData;

    @Autowired
    private UnitsBootstrap bootstrap;

    @Autowired
    private UnitService unitService;

    @Autowired
    private UnitConversionResolver resolver;

    @Autowired
    private MessageResolver messages;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test // FM-U-7, Q-I18N-7: every shipped unit with its global conversions in the installation language (en)
    @Transactional(readOnly = true)
    void shippedData_isCompleteInTheInstallationLanguage() {
        assertShippedDataComplete();
        assertThat(shipped().get(ShippedUnit.TABLESPOON).getAbbreviation()).isEqualTo("tbsp");
    }

    @Test // FM-U-7: the shipped conversions resolve; bulb ↔ clove is not global
    void shippedConversions_resolve() {
        assertThat(resolve("1", ShippedUnit.TABLESPOON, ShippedUnit.TEASPOON)).isEqualByComparingTo("3");
        assertThat(resolve("2", ShippedUnit.CUP, ShippedUnit.MILLILITRE)).isEqualByComparingTo("500");
        assertThat(resolve("1.5", ShippedUnit.LITRE, ShippedUnit.MILLILITRE)).isEqualByComparingTo("1500");
        assertThat(resolve("250", ShippedUnit.GRAM, ShippedUnit.KILOGRAM)).isEqualByComparingTo("0.25");
        assertThat(resolve("1", ShippedUnit.CUP, ShippedUnit.LITRE)).isEqualByComparingTo("0.25");
        assertThatThrownBy(() -> resolve("1", ShippedUnit.BULB, ShippedUnit.CLOVE))
                .hasMessage("CONVERSION_NOT_FOUND");
        assertThatThrownBy(() -> resolve("1", ShippedUnit.GRAM, ShippedUnit.MILLILITRE))
                .hasMessage("CONVERSION_NOT_FOUND");
    }

    @Test // FM-U-7: a shipped unit is found by its code whatever it is called now
    void shippedUnits_canBeFoundByTheirCode() {
        assertThat(unitService.findShipped(ShippedUnit.GRAM)).hasValueSatisfying(gram -> {
            assertThat(gram.name()).isEqualTo("Gram");
            assertThat(gram.kind()).isEqualTo(UnitKind.WEIGHT);
            assertThat(gram.usageCount()).isPositive();
        });
    }

    @Test // Q-I18N-7: a later start creates nothing
    void laterStart_changesNothing() {
        long unitCount = units.count();
        long conversionCount = conversions.count();

        bootstrap.initialize();

        assertThat(units.count()).isEqualTo(unitCount);
        assertThat(conversions.count()).isEqualTo(conversionCount);
    }

    @Test // Q-I18N-7, FM-U-7: instances installing at the same time create the shipped data exactly once
    void concurrentFirstInstallation_createsTheDataOnce() throws Exception {
        try {
            for (int round = 0; round < INSTALLATION_ROUNDS; round++) {
                removeShippedData();
                parallelInitialize();
                transactions().executeWithoutResult(status -> assertShippedDataComplete());
            }
        } finally {
            bootstrap.initialize(); // never leave the shared database without its shipped data
        }
    }

    @Test // D11: the database refuses equal unit names and abbreviations ignoring case and accents
    void constraints_refuseEqualNamesAndAbbreviations() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        units.saveAndFlush(new Unit(draft("Kanne " + suffix, "kn" + suffix)));

        assertThatThrownBy(() -> units.saveAndFlush(new Unit(draft("KÄNNE " + suffix, "other" + suffix))))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, rejected -> assertThat(
                        UnitConstraints.isViolated(rejected, UnitConstraints.UNIT_NAME)).isTrue());
        assertThatThrownBy(() -> units.saveAndFlush(new Unit(draft("Krug " + suffix, "KN" + suffix))))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, rejected -> assertThat(
                        UnitConstraints.isViolated(rejected, UnitConstraints.UNIT_ABBREVIATION)).isTrue());
    }

    @Test // FM-U-1: the database refuses a second global conversion of a pair, also in the other direction
    void constraint_refusesASecondConversionOfAPairInEitherDirection() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Unit a = units.saveAndFlush(new Unit(draft("A " + suffix, "a" + suffix)));
        Unit b = units.saveAndFlush(new Unit(draft("B " + suffix, "b" + suffix)));
        conversions.saveAndFlush(UnitConversion.global(a, b, BigDecimal.TWO, null));

        assertThatThrownBy(() -> conversions.saveAndFlush(UnitConversion.global(b, a, new BigDecimal("0.5"), null)))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, rejected -> assertThat(
                        UnitConstraints.isViolated(rejected, UnitConstraints.CONVERSION_PAIR)).isTrue());
    }

    @Test // W08.4, D11: the database refuses equal container type names
    void constraint_refusesEqualContainerTypeNames() {
        String name = "Glas " + UUID.randomUUID();
        ContainerType first = new ContainerType(1);
        first.change(new ContainerTypeDraft(name, BigDecimal.ONE, null, null, null, true), null);
        containerTypes.saveAndFlush(first);
        ContainerType second = new ContainerType(2);
        second.change(new ContainerTypeDraft(name.toUpperCase(Locale.ROOT), BigDecimal.ONE, null, null, null, true),
                null);

        assertThatThrownBy(() -> containerTypes.saveAndFlush(second))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, rejected -> assertThat(
                        UnitConstraints.isViolated(rejected, UnitConstraints.CONTAINER_TYPE_NAME)).isTrue());
    }

    private void assertShippedDataComplete() {
        Map<ShippedUnit, Unit> shipped = shipped();
        assertThat(shipped).hasSize(ShippedUnit.values().length);
        shipped.forEach((code, unit) -> {
            assertThat(unit.getName()).isEqualTo(messages.resolve(code.nameKey(), Locale.ENGLISH));
            assertThat(unit.getNamePlural()).isEqualTo(messages.resolve(code.pluralKey(), Locale.ENGLISH));
            assertThat(unit.getAbbreviation()).isEqualTo(messages.resolve(code.abbreviationKey(), Locale.ENGLISH));
            assertThat(unit.getKind()).isEqualTo(code.kind());
            assertThat(unit.getDecimals()).isEqualTo(code.decimals());
            assertThat(unit.isActive()).isTrue();
            assertThat(unit.getDescription()).isEmpty();
            assertThat(unit.getCreatedBy()).as("created by the system").isNull();
        });
        Set<Long> shippedIds = shipped.values().stream().map(Unit::getId).collect(Collectors.toSet());
        List<UnitConversion> globalConversions = conversions.findByScopeTypeAndScopeOwnerId(ConversionScope.GLOBAL,
                UnitConversion.GLOBAL_OWNER).stream()
                .filter(conversion -> shippedIds.contains(conversion.getFromUnit().getId())).toList();
        assertThat(globalConversions).hasSize(ShippedConversion.values().length);
        for (ShippedConversion conversion : ShippedConversion.values()) {
            assertThat(globalConversions).anySatisfy(stored -> {
                assertThat(stored.getFromUnit().getId()).isEqualTo(shipped.get(conversion.from()).getId());
                assertThat(stored.getToUnit().getId()).isEqualTo(shipped.get(conversion.to()).getId());
                assertThat(stored.getFactor()).isEqualByComparingTo(conversion.factor());
                assertThat(stored.getNote()).isEmpty();
            });
        }
        assertThat(shippedData.existsByDataSet(ShippedDataSet.UNITS)).isTrue();
    }

    private BigDecimal resolve(String amount, ShippedUnit from, ShippedUnit to) {
        return resolver.resolve(new BigDecimal(amount), id(from), id(to), ConversionContext.global()).result();
    }

    private long id(ShippedUnit shipped) {
        return units.findByShippedUnit(shipped).orElseThrow().getId();
    }

    private Map<ShippedUnit, Unit> shipped() {
        return units.findAll().stream().filter(unit -> unit.getShippedUnit().isPresent())
                .collect(Collectors.toMap(unit -> unit.getShippedUnit().orElseThrow(), Function.identity()));
    }

    /** Deletes the shipped units with their conversions and the marker, as if the database were new. */
    private void removeShippedData() {
        transactions().executeWithoutResult(status -> {
            Set<Long> shippedIds = shipped().values().stream().map(Unit::getId).collect(Collectors.toSet());
            conversions.deleteAll(conversions.findAll().stream()
                    .filter(conversion -> shippedIds.contains(conversion.getLowUnitId())
                            || shippedIds.contains(conversion.getHighUnitId())).toList());
            conversions.flush();
            units.deleteAll(shipped().values());
            shippedData.deleteAll();
        });
    }

    private void parallelInitialize() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_STARTS)) {
            List<Future<?>> starts = IntStream.range(0, PARALLEL_STARTS).<Future<?>>mapToObj(index ->
                    executor.submit(() -> {
                        start.await();
                        bootstrap.initialize();
                        return null;
                    })).toList();
            start.countDown();
            for (Future<?> finished : starts) {
                finished.get();
            }
        }
    }

    private TransactionTemplate transactions() {
        return new TransactionTemplate(transactionManager);
    }

    private static UnitDraft draft(String name, String abbreviation) {
        return new UnitDraft(name, name, abbreviation, UnitKind.COUNT, 0, null, true);
    }

    @Test // D11: the comparison keys of the shipped abbreviations differ in every shipped language
    void shippedAbbreviationsAndNames_areUniqueInEveryLanguage() {
        for (Locale language : List.of(Locale.ENGLISH, Locale.GERMAN)) {
            for (Function<ShippedUnit, String> key : List.<Function<ShippedUnit, String>>of(ShippedUnit::nameKey,
                    ShippedUnit::abbreviationKey)) {
                assertThat(Arrays.stream(ShippedUnit.values())
                        .map(unit -> UniqueNames.comparisonKey(messages.resolve(key.apply(unit), language)))
                        .distinct()).as("%s", language).hasSize(ShippedUnit.values().length);
            }
        }
    }
}
