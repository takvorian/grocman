package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * The resolution of unit conversions (FM-U-2, FM-U-3, FM-U-4), free of persistence so that every rule is tested on
 * its own. {@link UnitConversionResolver} supplies the conversions of the context and names the units.
 *
 * <ol>
 *   <li><b>Precedence per pair:</b> for every unordered pair of units only the conversion of the most specific
 *       {@link ResolutionLevel} is kept (barcode → product → parent product → global). A barcode conversion for
 *       package ↔ g therefore hides the product's and the global one for that pair.</li>
 *   <li><b>The same said in another unit (D32):</b> two conversions of different levels also count as the same pair
 *       when they share a unit and their other units are convertible into each other by global conversions between
 *       measures (weight, volume, kitchen; {@link UnitKind#isMeasure}): 1 bottle = 500 ml at the barcode replaces
 *       1 bottle = 1 l of the product altogether, instead of only for bottle ↔ ml. Global conversions between measures
 *       are never hidden this way. A global conversion with a count or package unit (1 box = 500 g) is a general
 *       assumption: it is hidden as soon as the more specific conversions, together with those between measures,
 *       connect its two units, also over several steps (1 box = 10 pieces at the barcode, 1 piece = 60 g of the
 *       product).</li>
 *   <li><b>Shortest path:</b> over the kept conversions, each usable in both directions (FM-U-2), the path from A to
 *       B with the fewest steps is used (chains such as package → g → kg). Cycles do no harm: every unit is visited
 *       once.</li>
 *   <li><b>Ties:</b> among several shortest paths the one is taken whose steps come from the more specific level, then
 *       lead to the unit with the smaller id, then use the conversion with the smaller id. The steps are compared from
 *       the unit with the smaller id onwards, whichever way the amount is converted: B → A uses the conversions of
 *       A → B in reverse (FM-U-2), also when several paths contradict each other. The result depends only on the
 *       data, never on the order the conversions were read in.</li>
 *   <li><b>Arithmetic:</b> exact: the amount is multiplied by every factor used forwards and divided once by the
 *       product of the factors used backwards, rounded half up to {@value #AMOUNT_SCALE} decimal places
 *       ({@code DECIMAL(15,4)}). There is no rounding along the path, so g → kg → g in one resolution returns the
 *       amount itself, and 1 tsp → tbsp is 0.3333. Two separate resolutions (g → kg stored, later kg → g) can differ
 *       by at most half a unit of the fourth decimal place of the intermediate amount times the factor back
 *       (1234.5678 g → 1.2346 kg → 1234.6 g); with the shipped decimal places shown (g: 0) that is not visible.</li>
 *   <li><b>Range:</b> a result with more than {@value #AMOUNT_INTEGER_DIGITS} digits before the decimal point, or a
 *       non-zero amount that rounds to 0, is {@link ConversionOutcome.OutOfRange}: never a silently wrong number.</li>
 *   <li><b>Identity:</b> A → A is the amount itself, without any conversion.</li>
 *   <li>There is never an estimate and never a silent 1:1 (FM-U-4): without a path the outcome is
 *       {@link ConversionOutcome.NoPath}.</li>
 * </ol>
 */
public final class UnitConverter {

    /** Decimal places of an amount ({@code DECIMAL(15,4)}). */
    public static final int AMOUNT_SCALE = 4;
    /** Digits before the decimal point of an amount ({@code DECIMAL(15,4)}). */
    public static final int AMOUNT_INTEGER_DIGITS = 11;
    private static final BigDecimal AMOUNT_LIMIT = BigDecimal.TEN.pow(AMOUNT_INTEGER_DIGITS);

    /** A conversion seen from one of its units. */
    private record Edge(long neighbour, CandidateConversion conversion) {
    }

    /** More specific level first, then the smaller unit id, then the smaller conversion id. */
    private static final Comparator<Edge> PREFERENCE = Comparator
            .comparing((Edge edge) -> edge.conversion().level())
            .thenComparingLong(Edge::neighbour)
            .thenComparingLong(edge -> edge.conversion().conversionId());

    /** Of two conversions of the same pair, the more specific one, then the one with the smaller id. */
    private static final Comparator<CandidateConversion> PRECEDENCE = Comparator
            .comparing(CandidateConversion::level)
            .thenComparingLong(CandidateConversion::conversionId);

    /** The conversions that take part, as a graph: every unit with the conversions it is on. */
    private final Map<Long, List<Edge>> graph;
    /** Paths found so far, by {@code [smaller id, larger id]}: many amounts of one list mostly share a few pairs. */
    private final Map<List<Long>, Optional<List<ConversionStep>>> paths = new HashMap<>();

    private UnitConverter(Collection<CandidateConversion> candidates) {
        this.graph = graph(chooseConversions(candidates));
    }

    /**
     * A converter over the conversions of one context, for any number of amounts (FM-U-8: a list showing every amount
     * in a second unit chooses the conversions and builds the graph once). Not thread-safe: use one per call.
     *
     * @param candidates the conversions of every level of the context, in any order
     */
    public static UnitConverter over(Collection<CandidateConversion> candidates) {
        return new UnitConverter(candidates);
    }

    /** Converts one amount over {@code candidates}; see {@link #over} for many. */
    public static ConversionOutcome convert(BigDecimal amount, long fromUnitId, long toUnitId,
            Collection<CandidateConversion> candidates) {
        return over(candidates).convert(amount, fromUnitId, toUnitId);
    }

    /** Converts {@code amount} from one unit to another (FM-U-3). */
    public ConversionOutcome convert(BigDecimal amount, long fromUnitId, long toUnitId) {
        Optional<List<ConversionStep>> path = path(fromUnitId, toUnitId);
        if (path.isEmpty()) {
            return new ConversionOutcome.NoPath();
        }
        BigDecimal result = follow(path.get(), amount, BigDecimal.ONE);
        if (!fitsAmount(result) || amount.signum() != 0 && result.signum() == 0) {
            return new ConversionOutcome.OutOfRange(path.get());
        }
        return new ConversionOutcome.Converted(result, path.get());
    }

    /** Whether {@code amount} has at most {@value #AMOUNT_INTEGER_DIGITS} digits before the decimal point. */
    static boolean fitsAmount(BigDecimal amount) {
        return amount.abs().compareTo(AMOUNT_LIMIT) < 0;
    }

    /**
     * Which conversions take part (rules 1 and 2, FM-U-3 with D32), from the most specific one downwards: a conversion
     * is dropped when one that takes part already covers its pair, exactly or in the wider sense of D32. A dropped
     * conversion hides nothing itself. The one place that decides between levels.
     */
    static Collection<CandidateConversion> chooseConversions(Collection<CandidateConversion> candidates) {
        List<CandidateConversion> measures = candidates.stream().filter(CandidateConversion::isGlobalMeasure).toList();
        ConnectedUnits sameMeasure = new ConnectedUnits(measures);
        List<CandidateConversion> chosen = new ArrayList<>();
        for (CandidateConversion candidate : sorted(candidates, level -> level != ResolutionLevel.GLOBAL)) {
            if (chosen.stream().noneMatch(kept -> samePair(kept, candidate)
                    || coversWider(kept, candidate, sameMeasure))) {
                chosen.add(candidate);
            }
        }
        ConnectedUnits explained = new ConnectedUnits(Stream.concat(measures.stream(), chosen.stream()).toList());
        for (CandidateConversion candidate : sorted(candidates, level -> level == ResolutionLevel.GLOBAL)) {
            boolean assumed = candidate.isGlobalMeasure()
                    || !explained.areConnected(candidate.fromUnitId(), candidate.toUnitId());
            if (assumed && chosen.stream().noneMatch(kept -> samePair(kept, candidate))) {
                chosen.add(candidate);
            }
        }
        return chosen;
    }

    private static List<CandidateConversion> sorted(Collection<CandidateConversion> candidates,
            Predicate<ResolutionLevel> levels) {
        return candidates.stream().filter(candidate -> levels.test(candidate.level())).sorted(PRECEDENCE).toList();
    }

    private static boolean samePair(CandidateConversion one, CandidateConversion other) {
        return one.fromUnitId() == other.fromUnitId() && one.toUnitId() == other.toUnitId()
                || one.fromUnitId() == other.toUnitId() && one.toUnitId() == other.fromUnitId();
    }

    /**
     * D32: {@code kept} is of another, more specific level, shares a unit, and the other two units measure the same.
     */
    private static boolean coversWider(CandidateConversion kept, CandidateConversion other, ConnectedUnits measures) {
        if (kept.level() == other.level()) {
            return false;
        }
        long a = kept.fromUnitId();
        long b = kept.toUnitId();
        long c = other.fromUnitId();
        long d = other.toUnitId();
        return a == c && measures.areConnected(b, d) || a == d && measures.areConnected(b, c)
                || b == c && measures.areConnected(a, d) || b == d && measures.areConnected(a, c);
    }

    /** Which units some conversions connect, directly or over several steps. */
    private static final class ConnectedUnits {

        private final Map<Long, Long> representatives = new HashMap<>();

        ConnectedUnits(Collection<CandidateConversion> conversions) {
            conversions.forEach(conversion -> representatives.put(representative(conversion.fromUnitId()),
                    representative(conversion.toUnitId())));
        }

        boolean areConnected(long one, long other) {
            return representative(one) == representative(other);
        }

        private long representative(long unit) {
            long current = unit;
            while (representatives.getOrDefault(current, current) != current) {
                current = representatives.get(current);
            }
            return current;
        }
    }

    /** The path between two units, always searched from the smaller id, so that there and back use the same one. */
    Optional<List<ConversionStep>> path(long fromUnitId, long toUnitId) {
        long low = Math.min(fromUnitId, toUnitId);
        long high = Math.max(fromUnitId, toUnitId);
        Optional<List<ConversionStep>> path = paths.computeIfAbsent(List.of(low, high),
                pair -> shortestPath(low, high));
        return fromUnitId == low ? path : path.map(UnitConverter::reversed);
    }

    /** The units with a {@link #path} to {@code unitId}, itself among them. */
    Set<Long> unitsConvertibleTo(long unitId) {
        return distancesTo(unitId).keySet();
    }

    /** The same path in the other direction. */
    static List<ConversionStep> reversed(List<ConversionStep> steps) {
        return steps.reversed().stream().map(step -> new ConversionStep(step.conversion(), !step.inverse())).toList();
    }

    /**
     * The shortest path from one unit to another over the chosen conversions; empty when there is none. The path
     * from a unit to itself has no step.
     */
    private Optional<List<ConversionStep>> shortestPath(long fromUnitId, long toUnitId) {
        Map<Long, Integer> stepsToTarget = distancesTo(toUnitId);
        if (!stepsToTarget.containsKey(fromUnitId)) {
            return Optional.empty();
        }
        List<ConversionStep> steps = new ArrayList<>();
        long current = fromUnitId;
        while (current != toUnitId) {
            int remaining = stepsToTarget.get(current);
            Edge next = graph.get(current).stream()
                    .filter(edge -> stepsToTarget.getOrDefault(edge.neighbour(), Integer.MAX_VALUE) == remaining - 1)
                    .min(PREFERENCE).orElseThrow();
            steps.add(new ConversionStep(next.conversion(), next.conversion().fromUnitId() != current));
            current = next.neighbour();
        }
        return Optional.of(List.copyOf(steps));
    }

    /** {@code dividend} × forward factors ÷ {@code divisor} ÷ backward factors, with a single rounding at the end. */
    static BigDecimal follow(List<ConversionStep> steps, BigDecimal dividend, BigDecimal divisor) {
        return followExactly(steps, dividend, divisor).rounded(AMOUNT_SCALE);
    }

    /** Likewise, not rounded. */
    static Quotient followExactly(List<ConversionStep> steps, BigDecimal dividend, BigDecimal divisor) {
        BigDecimal numerator = dividend;
        BigDecimal denominator = divisor;
        for (ConversionStep step : steps) {
            if (step.inverse()) {
                denominator = denominator.multiply(step.conversion().factor());
            } else {
                numerator = numerator.multiply(step.conversion().factor());
            }
        }
        return new Quotient(numerator, denominator);
    }

    private static Map<Long, List<Edge>> graph(Collection<CandidateConversion> conversions) {
        Map<Long, List<Edge>> graph = new HashMap<>();
        for (CandidateConversion conversion : conversions) {
            graph.computeIfAbsent(conversion.fromUnitId(), unit -> new ArrayList<>())
                    .add(new Edge(conversion.toUnitId(), conversion));
            graph.computeIfAbsent(conversion.toUnitId(), unit -> new ArrayList<>())
                    .add(new Edge(conversion.fromUnitId(), conversion));
        }
        return graph;
    }

    /** Breadth-first search from the target: the number of steps from every reachable unit to it. */
    private Map<Long, Integer> distancesTo(long target) {
        Map<Long, Integer> distances = new HashMap<>();
        distances.put(target, 0);
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(target);
        while (!queue.isEmpty()) {
            long unit = queue.poll();
            int next = distances.get(unit) + 1;
            for (Edge edge : graph.getOrDefault(unit, List.of())) {
                if (distances.putIfAbsent(edge.neighbour(), next) == null) {
                    queue.add(edge.neighbour());
                }
            }
        }
        return distances;
    }
}
