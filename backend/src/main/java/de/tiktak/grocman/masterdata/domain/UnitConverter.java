package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The resolution of unit conversions (FM-U-2, FM-U-3, FM-U-4), free of persistence so that every rule is tested on
 * its own. {@link UnitConversionResolver} supplies the conversions of the context and names the units.
 *
 * <ol>
 *   <li><b>Precedence per pair:</b> for every unordered pair of units only the conversion of the most specific
 *       {@link ResolutionLevel} is kept (barcode → product → parent product → global). A barcode conversion for
 *       package ↔ g therefore hides the product's and the global one for that pair, but not for any other pair.</li>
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
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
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
        BigDecimal result = apply(amount, path.get());
        if (result.abs().compareTo(AMOUNT_LIMIT) >= 0 || amount.signum() != 0 && result.signum() == 0) {
            return new ConversionOutcome.OutOfRange(path.get());
        }
        return new ConversionOutcome.Converted(result, path.get());
    }

    /**
     * Which conversions take part (rule 1, FM-U-3): per unordered pair of units the one of the most specific level,
     * then the smaller id. The one place that decides between levels; a different rule (open question to the owner:
     * contradicting conversions of different levels on one path) replaces only this function.
     */
    static Collection<CandidateConversion> chooseConversions(Collection<CandidateConversion> candidates) {
        Map<List<Long>, CandidateConversion> winners = new HashMap<>();
        for (CandidateConversion candidate : candidates) {
            List<Long> pair = List.of(Math.min(candidate.fromUnitId(), candidate.toUnitId()),
                    Math.max(candidate.fromUnitId(), candidate.toUnitId()));
            winners.merge(pair, candidate, (kept, other) -> PRECEDENCE.compare(kept, other) <= 0 ? kept : other);
        }
        return winners.values();
    }

    /** The path between two units, always searched from the smaller id, so that there and back use the same one. */
    private Optional<List<ConversionStep>> path(long fromUnitId, long toUnitId) {
        long low = Math.min(fromUnitId, toUnitId);
        long high = Math.max(fromUnitId, toUnitId);
        Optional<List<ConversionStep>> path = paths.computeIfAbsent(List.of(low, high),
                pair -> shortestPath(low, high));
        return fromUnitId == low ? path : path.map(UnitConverter::reversed);
    }

    private static List<ConversionStep> reversed(List<ConversionStep> steps) {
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

    /** {@code amount} × forward factors ÷ backward factors, with a single rounding at the end. */
    private static BigDecimal apply(BigDecimal amount, List<ConversionStep> steps) {
        BigDecimal numerator = amount;
        BigDecimal denominator = BigDecimal.ONE;
        for (ConversionStep step : steps) {
            if (step.inverse()) {
                denominator = denominator.multiply(step.conversion().factor());
            } else {
                numerator = numerator.multiply(step.conversion().factor());
            }
        }
        return numerator.divide(denominator, AMOUNT_SCALE, ROUNDING);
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
