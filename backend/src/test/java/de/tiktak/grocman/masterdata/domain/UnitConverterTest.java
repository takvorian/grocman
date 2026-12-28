package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The resolution core (FM-U-2, FM-U-3, FM-U-4) with conversions of every level held in memory. */
class UnitConverterTest {

    private static final long GRAM = 1;
    private static final long KILOGRAM = 2;
    private static final long MILLILITRE = 3;
    private static final long PACKAGE = 5;
    private static final long PIECE = 6;
    private static final long TABLESPOON = 7;
    private static final long TEASPOON = 8;
    private static final long CUP = 9;
    private static final long BULB = 10;
    private static final long CLOVE = 11;
    private static final long LITRE = 12;
    private static final long BOTTLE = 13;
    private static final long X = 20;
    private static final long Y = 21;
    private static final long Z = 22;
    /** The units with a size of their own ({@link UnitKind#isMeasure}); the others are packages and pieces. */
    private static final Set<Long> MEASURES = Set.of(GRAM, KILOGRAM, MILLILITRE, TABLESPOON, TEASPOON, CUP, LITRE);
    private static final int RANDOM_UNITS = 8;
    private static final int RANDOM_CONVERSIONS = 12;

    private static final CandidateConversion KG_G = global(101, KILOGRAM, GRAM, "1000");
    private static final CandidateConversion TBSP_ML = global(102, TABLESPOON, MILLILITRE, "15");
    private static final CandidateConversion TSP_ML = global(103, TEASPOON, MILLILITRE, "5");
    private static final CandidateConversion CUP_ML = global(104, CUP, MILLILITRE, "250");
    private static final List<CandidateConversion> SHIPPED = List.of(KG_G, TBSP_ML, TSP_ML, CUP_ML);

    @Test // FM-U-3: A → A is the amount itself, without any conversion
    void sameUnit_isTheAmountItself() {
        assertThat(converted("12.5", GRAM, GRAM, List.of())).isEqualTo(new ConversionOutcome.Converted(
                new BigDecimal("12.5000"), List.of()));
        assertThat(converted("3", BULB, BULB, SHIPPED).steps()).isEmpty();
    }

    @Test // FM-U-2: a conversion is valid in both directions
    void conversion_worksInBothDirections() {
        ConversionOutcome.Converted forward = converted("2", KILOGRAM, GRAM, SHIPPED);
        ConversionOutcome.Converted backward = converted("500", GRAM, KILOGRAM, SHIPPED);

        assertThat(forward.amount()).isEqualByComparingTo("2000");
        assertThat(forward.steps()).containsExactly(new ConversionStep(KG_G, false));
        assertThat(backward.amount()).isEqualTo(new BigDecimal("0.5000"));
        assertThat(backward.steps()).containsExactly(new ConversionStep(KG_G, true));
        assertThat(backward.steps().getFirst().fromUnitId()).isEqualTo(GRAM);
        assertThat(backward.steps().getFirst().toUnitId()).isEqualTo(KILOGRAM);
    }

    @Test // FM-U-2: the stored direction makes no difference to the result
    void storedDirection_doesNotChangeTheResult() {
        CandidateConversion gramToKilogram = global(105, GRAM, KILOGRAM, "0.001");

        assertThat(converted("2", KILOGRAM, GRAM, List.of(gramToKilogram)).amount()).isEqualByComparingTo("2000");
        assertThat(converted("2", KILOGRAM, GRAM, List.of(KG_G)).amount()).isEqualByComparingTo("2000");
    }

    @Test // FM-U-3: conversions are chained (package → g → kg)
    void conversions_areChained() {
        CandidateConversion packageGram = candidate(201, PACKAGE, GRAM, "500", ResolutionLevel.PRODUCT);

        ConversionOutcome.Converted result = converted("3", PACKAGE, KILOGRAM, append(SHIPPED, packageGram));

        assertThat(result.amount()).isEqualTo(new BigDecimal("1.5000"));
        assertThat(result.steps()).containsExactly(new ConversionStep(packageGram, false),
                new ConversionStep(KG_G, true));
    }

    @Test // FM-U-3 worked example (W07): Penne, 1 package = 500 g (barcode 4311…) or 1,000 g (barcode 8076…)
    void penne_dependsOnTheScannedBarcode() {
        CandidateConversion barcode4311 = candidate(301, PACKAGE, GRAM, "500", ResolutionLevel.BARCODE);
        CandidateConversion barcode8076 = candidate(302, PACKAGE, GRAM, "1000", ResolutionLevel.BARCODE);

        assertThat(converted("1", PACKAGE, GRAM, append(SHIPPED, barcode8076)).amount())
                .isEqualByComparingTo("1000");
        assertThat(converted("1", PACKAGE, GRAM, append(SHIPPED, barcode4311)).amount()).isEqualByComparingTo("500");
        // FM-U-4: without a barcode "package" cannot be converted for Penne: no estimate, no 1:1
        assertThat(UnitConverter.convert(BigDecimal.ONE, PACKAGE, GRAM, SHIPPED))
                .isEqualTo(new ConversionOutcome.NoPath());
    }

    @Test // FM-U-3: per pair the most specific level wins: barcode → product → parent product → global
    void mostSpecificLevel_winsPerPair() {
        CandidateConversion global = candidate(401, PACKAGE, GRAM, "100", ResolutionLevel.GLOBAL);
        CandidateConversion parent = candidate(402, PACKAGE, GRAM, "200", ResolutionLevel.PARENT_PRODUCT);
        CandidateConversion product = candidate(403, GRAM, PACKAGE, "0.004", ResolutionLevel.PRODUCT);
        CandidateConversion barcode = candidate(404, PACKAGE, GRAM, "1000", ResolutionLevel.BARCODE);

        assertThat(converted("1", PACKAGE, GRAM, List.of(global, parent, product, barcode)).amount())
                .isEqualByComparingTo("1000");
        assertThat(converted("1", PACKAGE, GRAM, List.of(barcode, product, parent, global)).steps())
                .extracting(step -> step.conversion().level()).containsExactly(ResolutionLevel.BARCODE);
        assertThat(converted("1", PACKAGE, GRAM, List.of(global, parent, product)).amount())
                .isEqualByComparingTo("250"); // FM-U-2: the product's conversion is stored g → package
        assertThat(converted("1", PACKAGE, GRAM, List.of(global, parent)).amount()).isEqualByComparingTo("200");
        assertThat(converted("1", PACKAGE, GRAM, List.of(global)).amount()).isEqualByComparingTo("100");
    }

    @Test // FM-U-3: precedence is per pair: a barcode conversion for one pair, a global one for the next pair
    void precedencePerPair_combinesLevelsOnOnePath() {
        CandidateConversion barcode = candidate(501, PACKAGE, GRAM, "1000", ResolutionLevel.BARCODE);
        CandidateConversion productGram = candidate(502, PACKAGE, GRAM, "250", ResolutionLevel.PRODUCT);
        CandidateConversion productKilogram = candidate(503, KILOGRAM, GRAM, "999", ResolutionLevel.PRODUCT);

        ConversionOutcome.Converted viaGlobal = converted("2", PACKAGE, KILOGRAM,
                append(SHIPPED, barcode, productGram));
        ConversionOutcome.Converted viaProduct = converted("2", PACKAGE, KILOGRAM,
                append(SHIPPED, barcode, productKilogram));

        assertThat(viaGlobal.amount()).isEqualTo(new BigDecimal("2.0000"));
        assertThat(viaGlobal.steps()).extracting(step -> step.conversion().level())
                .containsExactly(ResolutionLevel.BARCODE, ResolutionLevel.GLOBAL);
        assertThat(viaProduct.steps()).extracting(step -> step.conversion().conversionId()).containsExactly(501L, 503L);
    }

    @Test // FM-U-3: the shortest path is searched over the chosen conversions, whatever their levels
    void shorterPath_winsOverMoreSpecificConversionsOfOtherPairs() {
        CandidateConversion pieces = candidate(601, PACKAGE, PIECE, "10", ResolutionLevel.PARENT_PRODUCT);
        CandidateConversion grams = candidate(602, PIECE, GRAM, "60", ResolutionLevel.PARENT_PRODUCT);
        CandidateConversion direct = candidate(603, PACKAGE, GRAM, "500", ResolutionLevel.PARENT_PRODUCT);

        ConversionOutcome.Converted result = converted("1", PACKAGE, GRAM, append(SHIPPED, pieces, grams, direct));

        assertThat(result.amount()).isEqualByComparingTo("500");
        assertThat(result.steps()).containsExactly(new ConversionStep(direct, false));
    }

    @Test // FM-U-3, D32 (b): a global package is a general assumption: the scanned package replaces it altogether
    void globalPackage_isReplacedByTheScannedOne() {
        CandidateConversion barcode = candidate(604, PACKAGE, GRAM, "1000", ResolutionLevel.BARCODE);
        CandidateConversion assumed = global(605, PACKAGE, KILOGRAM, "0.4");
        List<CandidateConversion> scanned = append(SHIPPED, barcode, assumed);

        assertThat(converted("1", PACKAGE, KILOGRAM, scanned).amount()).isEqualByComparingTo("1");
        assertThat(converted("1", KILOGRAM, PACKAGE, scanned).amount()).isEqualByComparingTo("1");
        assertThat(converted("1", PACKAGE, KILOGRAM, append(SHIPPED, assumed)).amount()).isEqualByComparingTo("0.4");
    }

    @Test // FM-U-3, D32 (a): 10 pieces of 60 g replace the general box of 500 g; the box does not touch the piece
    void globalPackage_isReplacedByAChainOfMoreSpecificConversions() {
        CandidateConversion box = candidate(606, PACKAGE, PIECE, "10", ResolutionLevel.BARCODE);
        CandidateConversion piece = candidate(607, PIECE, GRAM, "60", ResolutionLevel.PRODUCT);
        CandidateConversion assumed = global(608, PACKAGE, GRAM, "500");
        List<CandidateConversion> scanned = append(SHIPPED, box, piece, assumed);

        assertThat(converted("1", PIECE, GRAM, scanned).amount()).isEqualByComparingTo("60");
        assertThat(converted("60", GRAM, PIECE, scanned).amount()).isEqualByComparingTo("1");
        assertThat(converted("1", PACKAGE, GRAM, scanned).amount()).isEqualByComparingTo("600");
        assertThat(converted("600", GRAM, PACKAGE, scanned).amount()).isEqualByComparingTo("1");
        assertThat(converted("1", PACKAGE, KILOGRAM, scanned).amount()).isEqualByComparingTo("0.6");
        List<CandidateConversion> unscanned = append(SHIPPED, piece, assumed);
        assertThat(converted("1", PACKAGE, GRAM, unscanned).amount()).isEqualByComparingTo("500");
        assertThat(converted("500", GRAM, PACKAGE, unscanned).amount()).isEqualByComparingTo("1");
        // without a weight of the piece the assumption is all there is
        assertThat(converted("1", PACKAGE, GRAM, append(SHIPPED, box, assumed)).amount()).isEqualByComparingTo("500");
    }

    @Test // FM-U-3: for its exact pair a more specific conversion wins over a global one between measures as well
    void globalMeasure_yieldsOnlyForItsExactPair() {
        CandidateConversion ownKilogram = candidate(609, KILOGRAM, GRAM, "999", ResolutionLevel.PRODUCT);
        CandidateConversion density = candidate(610, GRAM, MILLILITRE, "2", ResolutionLevel.BARCODE);

        assertThat(UnitConverter.chooseConversions(append(SHIPPED, density)))
                .containsExactlyInAnyOrderElementsOf(append(SHIPPED, density));
        assertThat(UnitConverter.chooseConversions(append(SHIPPED, ownKilogram)))
                .containsExactlyInAnyOrder(ownKilogram, TBSP_ML, TSP_ML, CUP_ML);
    }

    @Test // FM-U-4: no chain of conversions: no estimate, never 1:1; bulb ↔ clove is not global (FM-U-7)
    void noPath_isReported() {
        assertThat(UnitConverter.convert(BigDecimal.ONE, BULB, CLOVE, SHIPPED))
                .isEqualTo(new ConversionOutcome.NoPath());
        assertThat(UnitConverter.convert(BigDecimal.ONE, GRAM, MILLILITRE, SHIPPED))
                .isEqualTo(new ConversionOutcome.NoPath());
        assertThat(UnitConverter.convert(BigDecimal.ONE, PIECE, GRAM, List.of()))
                .isEqualTo(new ConversionOutcome.NoPath());
        CandidateConversion garlic = candidate(701, BULB, CLOVE, "10", ResolutionLevel.PRODUCT);
        assertThat(converted("2", BULB, CLOVE, append(SHIPPED, garlic)).amount()).isEqualByComparingTo("20");
    }

    @Test // FM-U-3: ties between equally short paths: more specific level first, then the smaller unit id
    void ties_areBrokenDeterministically() {
        List<CandidateConversion> viaY = List.of(global(801, X, Y, "2"), global(802, Y, Z, "3"));
        List<CandidateConversion> viaPiece = List.of(global(803, X, PIECE, "5"), global(804, PIECE, Z, "7"));
        List<CandidateConversion> all = append(viaY, viaPiece.toArray(CandidateConversion[]::new));

        assertThat(converted("1", X, Z, all).amount()).isEqualByComparingTo("35"); // unit 6 before unit 21
        List<CandidateConversion> reversed = new ArrayList<>(all);
        Collections.reverse(reversed);
        assertThat(converted("1", X, Z, reversed).steps()).isEqualTo(converted("1", X, Z, all).steps());

        CandidateConversion specific = candidate(805, X, Y, "2", ResolutionLevel.PRODUCT);
        assertThat(converted("1", X, Z, List.of(specific, global(802, Y, Z, "3"), viaPiece.get(0), viaPiece.get(1)))
                .amount()).isEqualByComparingTo("6"); // the product's step comes first
    }

    @Test // FM-U-2: there and back use the same path, also between equally short, contradicting ones
    void thereAndBack_useTheSamePath() {
        List<CandidateConversion> contradicting = List.of(global(811, 1, 10, "2"), global(812, 10, 21, "3"),
                global(813, 21, 2, "5"), global(814, 1, 11, "7"), global(815, 11, 20, "11"), global(816, 20, 2, "13"));

        assertThat(converted("1", 1, 2, contradicting).amount()).isEqualByComparingTo("30");
        assertThat(converted("30", 2, 1, contradicting).amount()).isEqualByComparingTo("1");
        assertThat(converted("30", 2, 1, contradicting).steps())
                .isEqualTo(mirrored(converted("1", 1, 2, contradicting).steps()));
    }

    @Test // FM-U-2, FM-U-3: the same with levels: each end alone would prefer the product's conversion next to it
    void thereAndBack_useTheSamePathAcrossLevels() {
        List<CandidateConversion> levels = List.of(candidate(821, 1, 10, "2", ResolutionLevel.PRODUCT),
                global(822, 10, 2, "3"), global(823, 1, 11, "5"),
                candidate(824, 11, 2, "7", ResolutionLevel.PRODUCT));

        assertThat(converted("1", 1, 2, levels).amount()).isEqualByComparingTo("6");
        assertThat(converted("6", 2, 1, levels).amount()).isEqualByComparingTo("1");
    }

    @Test // FM-U-2: in any graph, converting there and back returns the amount within the two roundings
    void thereAndBack_returnTheAmountInRandomGraphs() {
        Random random = new Random(20261222);
        BigDecimal amount = new BigDecimal("1000");
        int longPaths = 0;
        for (int round = 0; round < 50; round++) {
            List<CandidateConversion> graph = randomGraph(random);
            UnitConverter converter = UnitConverter.over(graph);
            for (long from = 1; from <= RANDOM_UNITS; from++) {
                for (long to = 1; to <= RANDOM_UNITS; to++) {
                    if (converter.convert(amount, from, to) instanceof ConversionOutcome.Converted there) {
                        ConversionOutcome.Converted back = converted(there.amount().toPlainString(), to, from, graph);
                        double backFactor = amount.doubleValue() / there.amount().doubleValue();
                        assertThat(back.steps()).isEqualTo(mirrored(there.steps()));
                        assertThat(back.amount().subtract(amount).abs().doubleValue())
                                .isLessThanOrEqualTo(0.000051 * (backFactor + 1));
                        longPaths += there.steps().size() > 1 ? 1 : 0;
                    }
                }
            }
        }
        assertThat(longPaths).as("paths of several steps").isGreaterThan(100);
    }

    @Test // FM-U-3: cycles do no harm; inconsistent cycles resolve by the shortest path
    void cycles_areHarmless() {
        List<CandidateConversion> cycle = List.of(global(901, X, Y, "2"), global(902, Y, Z, "2"),
                global(903, Z, X, "5"));

        assertThat(converted("1", X, Y, cycle).amount()).isEqualByComparingTo("2");
        assertThat(converted("1", X, Z, cycle).amount()).isEqualByComparingTo("0.2");
        assertThat(converted("1", Y, X, cycle).steps()).hasSize(1);
    }

    @Test // FM-U-3: exact arithmetic along the path, one rounding (half up, 4 places) at the end
    void arithmetic_isExactWithOneRoundingAtTheEnd() {
        assertThat(converted("1", TEASPOON, TABLESPOON, SHIPPED).amount()).isEqualTo(new BigDecimal("0.3333"));
        assertThat(converted("2", TEASPOON, TABLESPOON, SHIPPED).amount()).isEqualTo(new BigDecimal("0.6667"));
        assertThat(converted("1", TABLESPOON, TEASPOON, SHIPPED).amount()).isEqualTo(new BigDecimal("3.0000"));
        assertThat(converted("1", CUP, TABLESPOON, SHIPPED).amount()).isEqualTo(new BigDecimal("16.6667"));
        // 1/3 and back: rounding each step would give 0.9999
        List<CandidateConversion> thirds = List.of(global(1001, Y, X, "3"), global(1002, Y, Z, "3"));
        assertThat(converted("1", X, Z, thirds).amount()).isEqualTo(new BigDecimal("1.0000"));
        // half up, also for negative amounts
        List<CandidateConversion> tiny = List.of(global(1003, X, Y, "0.00005"));
        assertThat(converted("1", X, Y, tiny).amount()).isEqualTo(new BigDecimal("0.0001"));
        assertThat(converted("-1", X, Y, tiny).amount()).isEqualTo(new BigDecimal("-0.0001"));
        assertThat(converted("0", X, Y, tiny).amount()).isEqualTo(new BigDecimal("0.0000"));
    }

    @Test // FM-U-3: a round trip g → kg → g through a stored amount stays within the shown decimal places
    void roundTrip_doesNotDriftVisibly() {
        BigDecimal kilograms = converted("1234.5678", GRAM, KILOGRAM, SHIPPED).amount();
        BigDecimal grams = converted(kilograms.toPlainString(), KILOGRAM, GRAM, SHIPPED).amount();

        assertThat(kilograms).isEqualTo(new BigDecimal("1.2346"));
        assertThat(grams).isEqualTo(new BigDecimal("1234.6000"));
        assertThat(grams.subtract(new BigDecimal("1234.5678")).abs()).isLessThan(new BigDecimal("0.05"));
        assertThat(converted("1250", GRAM, KILOGRAM, SHIPPED).amount()).isEqualByComparingTo("1.25");
        assertThat(converted("1.25", KILOGRAM, GRAM, SHIPPED).amount()).isEqualByComparingTo("1250");
    }

    @Test // DECIMAL(15,4) / DECIMAL(18,6): a result that cannot be stored is reported, never a wrong number
    void limits_ofAmountsAndFactors() {
        CandidateConversion largest = global(1101, X, Y, "999999999999.999999");
        CandidateConversion smallest = global(1102, X, Z, "0.000001");

        assertThat(UnitConverter.convert(BigDecimal.ONE, X, Y, List.of(largest)))
                .isInstanceOf(ConversionOutcome.OutOfRange.class);
        assertThat(UnitConverter.convert(new BigDecimal("0.1"), X, Y, List.of(largest)))
                .isInstanceOf(ConversionOutcome.OutOfRange.class); // rounds to 10^11: 12 digits
        assertThat(converted("0.01", X, Y, List.of(largest)).amount())
                .isEqualTo(new BigDecimal("10000000000.0000"));
        assertThat(UnitConverter.convert(BigDecimal.ONE, Y, X, List.of(largest)))
                .isInstanceOf(ConversionOutcome.OutOfRange.class); // 10^-12 would become 0
        assertThat(converted("99999999999.9999", Y, X, List.of(largest)).amount())
                .isEqualTo(new BigDecimal("0.1000"));
        assertThat(UnitConverter.convert(new BigDecimal("99999999999.9999"), KILOGRAM, GRAM, SHIPPED))
                .isEqualTo(new ConversionOutcome.OutOfRange(List.of(new ConversionStep(KG_G, false))));
        assertThat(converted("99999999999.9999", GRAM, GRAM, SHIPPED).amount())
                .isEqualTo(new BigDecimal("99999999999.9999"));
        assertThat(UnitConverter.convert(BigDecimal.ONE, X, Z, List.of(smallest)))
                .isInstanceOf(ConversionOutcome.OutOfRange.class); // 0.000001 would become 0
        assertThat(converted("100", X, Z, List.of(smallest)).amount()).isEqualTo(new BigDecimal("0.0001"));
        assertThat(converted("1", Z, X, List.of(smallest)).amount()).isEqualTo(new BigDecimal("1000000.0000"));
    }

    @Test // FM-U-8: one converter over the conversions of a context converts many amounts, each like on its own
    void oneConverter_convertsManyAmounts() {
        CandidateConversion packageGram = candidate(401, PACKAGE, GRAM, "250", ResolutionLevel.PRODUCT);
        List<CandidateConversion> conversions = append(SHIPPED, packageGram);
        UnitConverter converter = UnitConverter.over(conversions);

        for (String amount : List.of("1", "2.5", "0", "-3", "1234.5678")) {
            assertThat(converter.convert(new BigDecimal(amount), PACKAGE, KILOGRAM))
                    .isEqualTo(UnitConverter.convert(new BigDecimal(amount), PACKAGE, KILOGRAM, conversions));
            assertThat(converter.convert(new BigDecimal(amount), TABLESPOON, TEASPOON))
                    .isEqualTo(UnitConverter.convert(new BigDecimal(amount), TABLESPOON, TEASPOON, conversions));
        }
        assertThat(converter.convert(new BigDecimal("4"), PACKAGE, KILOGRAM))
                .isEqualTo(new ConversionOutcome.Converted(new BigDecimal("1.0000"),
                        List.of(new ConversionStep(packageGram, false), new ConversionStep(KG_G, true))));
        assertThat(converter.convert(BigDecimal.ONE, BULB, CLOVE)).isEqualTo(new ConversionOutcome.NoPath());
        assertThat(converter.convert(new BigDecimal("99999999999"), KILOGRAM, GRAM))
                .isInstanceOf(ConversionOutcome.OutOfRange.class);
        assertThat(converter.convert(BigDecimal.ONE, KILOGRAM, GRAM)).isEqualTo(new ConversionOutcome.Converted(
                new BigDecimal("1000.0000"), List.of(new ConversionStep(KG_G, false))));
    }

    @Test // FM-U-3: the choice of conversions keeps exactly one per unordered pair, the most specific one
    void chooseConversions_keepsTheMostSpecificPerPair() {
        CandidateConversion product = candidate(501, GRAM, KILOGRAM, "0.001", ResolutionLevel.PRODUCT);
        CandidateConversion barcode = candidate(502, KILOGRAM, GRAM, "1000", ResolutionLevel.BARCODE);
        CandidateConversion otherGlobal = global(99, GRAM, KILOGRAM, "0.001");

        assertThat(UnitConverter.chooseConversions(List.of(KG_G, product, barcode, otherGlobal, TSP_ML)))
                .containsExactlyInAnyOrder(barcode, TSP_ML);
        assertThat(UnitConverter.chooseConversions(List.of(KG_G, otherGlobal))).containsExactly(otherGlobal);
    }

    @Test // FM-U-3, D32: the example of the deviation: two bottles, both directions, both target units
    void conflictingLevels_theMoreSpecificOneReplacesTheOtherAltogether() {
        CandidateConversion litre = global(601, LITRE, MILLILITRE, "1000");
        CandidateConversion product = candidate(602, BOTTLE, LITRE, "1", ResolutionLevel.PRODUCT);
        CandidateConversion barcode = candidate(603, BOTTLE, MILLILITRE, "500", ResolutionLevel.BARCODE);
        List<CandidateConversion> all = List.of(litre, product, barcode);

        assertThat(converted("1", BOTTLE, LITRE, all).amount()).isEqualTo(new BigDecimal("0.5000"));
        assertThat(converted("1", BOTTLE, MILLILITRE, all).amount()).isEqualTo(new BigDecimal("500.0000"));
        assertThat(converted("1", LITRE, BOTTLE, all).amount()).isEqualTo(new BigDecimal("2.0000"));
        assertThat(converted("1000", MILLILITRE, BOTTLE, all).amount()).isEqualTo(new BigDecimal("2.0000"));
        assertThat(converted("1", BOTTLE, LITRE, List.of(litre, product)).amount()).isEqualByComparingTo("1");
        // the direction in which each conversion is stored makes no difference
        for (CandidateConversion stored : List.of(product, candidate(604, LITRE, BOTTLE, "1",
                ResolutionLevel.PRODUCT))) {
            for (CandidateConversion scanned : List.of(barcode, candidate(605, MILLILITRE, BOTTLE, "0.002",
                    ResolutionLevel.BARCODE))) {
                assertThat(UnitConverter.chooseConversions(List.of(stored, litre, scanned)))
                        .containsExactlyInAnyOrder(scanned, litre);
            }
        }
    }

    @Test // FM-U-3, D32: between every two levels, over several global ones; a global package yields too
    void conflictingLevels_atEveryLevel() {
        List<CandidateConversion> measures = List.of(global(611, LITRE, MILLILITRE, "1000"),
                global(612, CUP, MILLILITRE, "250"));
        CandidateConversion parent = candidate(613, BOTTLE, CUP, "2", ResolutionLevel.PARENT_PRODUCT);
        CandidateConversion product = candidate(614, BOTTLE, LITRE, "1", ResolutionLevel.PRODUCT);
        CandidateConversion global = global(615, BOTTLE, CUP, "3");

        assertThat(UnitConverter.chooseConversions(append(measures, parent, product)))
                .containsExactlyInAnyOrderElementsOf(append(measures, product));
        assertThat(UnitConverter.chooseConversions(append(measures, product, global)))
                .containsExactlyInAnyOrderElementsOf(append(measures, product));
        assertThat(UnitConverter.chooseConversions(append(measures, global)))
                .containsExactlyInAnyOrderElementsOf(append(measures, global));
    }

    @Test // FM-U-3, D32: a global package connects nothing: the units beside it are not the same measure
    void globalPackage_makesNoUnitsConvertibleIntoEachOther() {
        CandidateConversion box = candidate(616, PACKAGE, PIECE, "10", ResolutionLevel.BARCODE);
        CandidateConversion slices = candidate(617, PIECE, X, "8", ResolutionLevel.PRODUCT);

        assertThat(UnitConverter.chooseConversions(List.of(box, slices, global(618, PACKAGE, X, "50"))))
                .containsExactlyInAnyOrder(box, slices);
    }

    @Test // FM-U-3, D32: no conflict: other measures, no global connection, or the same level
    void complementingLevels_areAllKept() {
        CandidateConversion litre = global(621, LITRE, MILLILITRE, "1000");
        CandidateConversion weight = candidate(622, BOTTLE, GRAM, "1050", ResolutionLevel.PRODUCT);
        CandidateConversion volume = candidate(623, BOTTLE, LITRE, "1", ResolutionLevel.PRODUCT);
        CandidateConversion sameLevel = candidate(624, BOTTLE, MILLILITRE, "750", ResolutionLevel.PRODUCT);
        CandidateConversion barcode = candidate(625, BOTTLE, MILLILITRE, "500", ResolutionLevel.BARCODE);
        CandidateConversion ownLitre = candidate(626, LITRE, MILLILITRE, "1000", ResolutionLevel.PARENT_PRODUCT);

        assertThat(UnitConverter.chooseConversions(List.of(litre, weight, barcode)))
                .containsExactlyInAnyOrder(litre, weight, barcode);
        assertThat(UnitConverter.chooseConversions(List.of(volume, barcode))).as("litre and ml not connected")
                .containsExactlyInAnyOrder(volume, barcode);
        assertThat(UnitConverter.chooseConversions(List.of(ownLitre, volume, barcode)))
                .as("connected by the product only").containsExactlyInAnyOrder(ownLitre, volume, barcode);
        assertThat(UnitConverter.chooseConversions(List.of(litre, volume, sameLevel))).as("one level")
                .containsExactlyInAnyOrder(litre, volume, sameLevel);
    }

    @Test // D32: a conversion that was dropped itself displaces nothing
    void droppedConversion_displacesNothing() {
        List<CandidateConversion> measures = List.of(global(631, LITRE, MILLILITRE, "1000"), KG_G);
        CandidateConversion barcode = candidate(632, GRAM, MILLILITRE, "0.9", ResolutionLevel.BARCODE);
        CandidateConversion dropped = candidate(633, GRAM, LITRE, "0.001", ResolutionLevel.PRODUCT);
        // shares litre with the dropped one, and kg and g measure the same; it shares no unit with the barcode's
        CandidateConversion parent = candidate(634, KILOGRAM, LITRE, "1.1", ResolutionLevel.PARENT_PRODUCT);

        assertThat(UnitConverter.chooseConversions(append(measures, dropped, parent))).doesNotContain(parent);
        assertThat(UnitConverter.chooseConversions(append(measures, barcode, dropped, parent)))
                .contains(barcode, parent).doesNotContain(dropped);
    }

    /** Random conversions between {@value #RANDOM_UNITS} units, most pairs unconnected, factors 2 to 5. */
    private static List<CandidateConversion> randomGraph(Random random) {
        List<CandidateConversion> graph = new ArrayList<>();
        ResolutionLevel[] levels = ResolutionLevel.values();
        for (int id = 1; id <= RANDOM_CONVERSIONS; id++) {
            long from = random.nextInt(1, RANDOM_UNITS + 1);
            long to = random.nextInt(1, RANDOM_UNITS + 1);
            if (from != to) {
                graph.add(candidate(id, from, to, Integer.toString(random.nextInt(2, 6)),
                        levels[random.nextInt(levels.length)]));
            }
        }
        return graph;
    }

    private static List<ConversionStep> mirrored(List<ConversionStep> steps) {
        return steps.reversed().stream().map(step -> new ConversionStep(step.conversion(), !step.inverse())).toList();
    }

    private static ConversionOutcome.Converted converted(String amount, long from, long to,
            List<CandidateConversion> candidates) {
        ConversionOutcome outcome = UnitConverter.convert(new BigDecimal(amount), from, to, candidates);
        assertThat(outcome).isInstanceOf(ConversionOutcome.Converted.class);
        return (ConversionOutcome.Converted) outcome;
    }

    private static CandidateConversion global(long id, long from, long to, String factor) {
        return candidate(id, from, to, factor, ResolutionLevel.GLOBAL);
    }

    private static CandidateConversion candidate(long id, long from, long to, String factor, ResolutionLevel level) {
        return new CandidateConversion(id, from, to, new BigDecimal(factor), level,
                MEASURES.contains(from) && MEASURES.contains(to));
    }

    private static List<CandidateConversion> append(List<CandidateConversion> base, CandidateConversion... more) {
        List<CandidateConversion> all = new ArrayList<>(base);
        all.addAll(List.of(more));
        return all;
    }
}
