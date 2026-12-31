package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Converts amounts between units for a conversion context (FM-U-3, FM-U-4): loads the conversions of every level of
 * the context, lets {@link UnitConverter} find and apply the path, and names the units. Inactive units and their
 * conversions take part: deactivating a unit only removes it from selection lists, amounts in it stay convertible.
 */
@Service
public class UnitConversionResolver {

    /** Parameters of {@code GET /unit-conversions/resolve} naming the units. */
    public static final String FROM_FIELD = "from";
    public static final String TO_FIELD = "to";

    /** Stands for the product in {@code CONVERSION_NOT_FOUND} when only the global conversions count. */
    private static final String NO_PRODUCT = "\u2013";

    private final UnitConversionRepository conversions;
    private final UnitRepository units;
    private final ProductRepository products;

    UnitConversionResolver(UnitConversionRepository conversions, UnitRepository units, ProductRepository products) {
        this.conversions = conversions;
        this.units = units;
        this.products = products;
    }

    /**
     * Converts {@code amount} from one unit to another with its calculation path.
     *
     * @param amount fits an amount ({@code DECIMAL(15,4)}); may be negative or 0
     * @throws ValidationException 400 {@code UNIT_UNKNOWN} on {@value #FROM_FIELD}/{@value #TO_FIELD}
     * @throws BusinessRuleException 422 {@code CONVERSION_NOT_FOUND} (arguments: the names of both units and of the
     *     product, a dash without product) when no chain of conversions connects the units,
     *     {@code CONVERSION_OUT_OF_RANGE} when the result cannot be stored as an amount
     */
    @Transactional(readOnly = true)
    public ConversionResult resolve(BigDecimal amount, long fromUnitId, long toUnitId, ConversionContext context) {
        return switch (tryResolve(amount, fromUnitId, toUnitId, context)) {
            case Resolution.Resolved resolved -> resolved.result();
            case Resolution.NoPath noPath -> throw new BusinessRuleException(ErrorCodes.CONVERSION_NOT_FOUND,
                    noPath.fromUnit().name(), noPath.toUnit().name(), productName(context));
            case Resolution.OutOfRange outOfRange -> throw new BusinessRuleException(
                    ErrorCodes.CONVERSION_OUT_OF_RANGE, outOfRange.fromUnit().name(), outOfRange.toUnit().name());
        };
    }

    /**
     * Like {@link #resolve}, but reports "no path" and "out of range" as a {@link Resolution} instead of an exception
     * (FM-U-8: display).
     *
     * @throws ValidationException 400 {@code UNIT_UNKNOWN} on {@value #FROM_FIELD}/{@value #TO_FIELD}; units read
     *     from stored records always exist (foreign keys)
     */
    @Transactional(readOnly = true)
    public Resolution tryResolve(BigDecimal amount, long fromUnitId, long toUnitId, ConversionContext context) {
        Optional<Unit> from = units.findById(fromUnitId);
        Optional<Unit> to = units.findById(toUnitId);
        requireFound(from, to);
        ConversionOutcome outcome = UnitConverter.convert(amount, fromUnitId, toUnitId, candidates(context));
        return resolution(amount, outcome, UnitSummary.of(from.get()), UnitSummary.of(to.get()),
                unitsOf(List.of(outcome)));
    }

    /**
     * Resolves many amounts in one context without exceptions (FM-U-8: a list showing every amount in a second
     * unit). The conversions of the context and the units are loaded once per call, not per amount: one query per
     * level of the context and one for the units.
     *
     * @return one resolution per query, in the order of the queries
     * @throws ValidationException 400 {@code UNIT_UNKNOWN} on {@code [i].from}/{@code [i].to} for a unit that does
     *     not exist; units read from stored records always exist (foreign keys)
     */
    @Transactional(readOnly = true)
    public List<Resolution> tryResolveAll(List<ConversionQuery> queries, ConversionContext context) {
        UnitConverter converter = UnitConverter.over(candidates(context));
        return resolutions(queries, queries.stream().map(query -> converted(query, converter)).toList());
    }

    /**
     * Like {@link #tryResolveAll}, for amounts that each have a context of their own, e.g. the stock entries of many
     * products: one query per scope and one for the units, however many amounts.
     *
     * @param contexts one per query
     * @return one resolution per query, in the order of the queries
     * @throws ValidationException as for {@link #tryResolveAll}
     */
    @Transactional(readOnly = true)
    public List<Resolution> tryResolveEach(List<ConversionQuery> queries, List<ConversionContext> contexts) {
        Map<ConversionContext, UnitConverter> converters = converters(contexts);
        return resolutions(queries, IntStream.range(0, queries.size())
                .mapToObj(index -> converted(queries.get(index), converters.get(contexts.get(index)))).toList());
    }

    /**
     * Likewise over conversions that are not saved yet (FM-IMP-3: an amount of a product that is imported together with
     * its conversions).
     *
     * @param planned every conversion that will count for the amount, each with its level
     */
    public static ConversionOutcome resolvePlanned(ConversionQuery query, Collection<CandidateConversion> planned) {
        return converted(query, UnitConverter.over(planned));
    }

    private static ConversionOutcome converted(ConversionQuery query, UnitConverter converter) {
        return converter.convert(query.amount(), query.fromUnitId(), query.toUnitId());
    }

    private List<Resolution> resolutions(List<ConversionQuery> queries, List<ConversionOutcome> outcomes) {
        Map<Long, UnitSummary> summaries = summaries(unitIds(queries), outcomes);
        requireFound(queries, summaries);
        List<Resolution> resolutions = new ArrayList<>();
        for (int index = 0; index < queries.size(); index++) {
            ConversionQuery query = queries.get(index);
            resolutions.add(resolution(query.amount(), outcomes.get(index), summaries.get(query.fromUnitId()),
                    summaries.get(query.toUnitId()), summaries));
        }
        return resolutions;
    }

    /**
     * Like {@link #tryResolveAll}, for a calculation that goes on with the converted amounts: they are not rounded, so
     * that one too small or too large to be stored still counts (FM-NU-5).
     *
     * @return one conversion per query, in the order of the queries; empty without a path (FM-U-4)
     * @throws ValidationException as for {@link #tryResolveAll}
     */
    @Transactional(readOnly = true)
    List<Optional<ExactConversion>> findExact(List<ConversionQuery> queries, ConversionContext context) {
        requireFound(queries, summaries(unitIds(queries), List.of()));
        UnitConverter converter = UnitConverter.over(candidates(context));
        return queries.stream().map(query -> converter.path(query.fromUnitId(), query.toUnitId())
                .map(steps -> new ExactConversion(query.amount(), steps))).toList();
    }

    /**
     * Converts amounts that each have a context of their own, e.g. those of many products, with one query per scope
     * however many amounts.
     *
     * @param queries units that exist
     * @param contexts one per query
     * @return one amount per query, in the order of the queries; empty without a path or out of range
     */
    List<Optional<BigDecimal>> convertEach(List<ConversionQuery> queries, List<ConversionContext> contexts) {
        Map<ConversionContext, UnitConverter> converters = converters(contexts);
        List<Optional<BigDecimal>> amounts = new ArrayList<>();
        for (int index = 0; index < queries.size(); index++) {
            ConversionQuery query = queries.get(index);
            ConversionOutcome outcome = converters.get(contexts.get(index)).convert(query.amount(),
                    query.fromUnitId(), query.toUnitId());
            amounts.add(outcome instanceof ConversionOutcome.Converted converted ? Optional.of(converted.amount())
                    : Optional.empty());
        }
        return amounts;
    }

    /**
     * Like {@link #convertEach}, for a calculation that goes on with the converted amounts: they are not rounded
     * (see {@link #findExact}).
     *
     * @return one conversion per query, in the order of the queries; empty without a path
     */
    List<Optional<ExactConversion>> findEachExact(List<ConversionQuery> queries, List<ConversionContext> contexts) {
        Map<ConversionContext, UnitConverter> converters = converters(contexts);
        List<Optional<ExactConversion>> found = new ArrayList<>();
        for (int index = 0; index < queries.size(); index++) {
            ConversionQuery query = queries.get(index);
            found.add(converters.get(contexts.get(index)).path(query.fromUnitId(), query.toUnitId())
                    .map(steps -> new ExactConversion(query.amount(), steps)));
        }
        return found;
    }

    /**
     * Adds up amounts in different units, e.g. the stock of a product and of its child products (FM-P-2): exactly, so
     * that three thirds are one and an amount too small to be stored still counts, with one rounding of the sum. One
     * query per scope however many sums.
     *
     * @param sums of units that exist
     * @return one result per sum, in their order
     */
    @Transactional(readOnly = true)
    public List<ConvertedSum> sumEach(List<ConversionSum> sums) {
        Map<ConversionContext, UnitConverter> converters = converters(sums.stream()
                .flatMap(ConversionSum::partsToConvert).map(ConversionSum.Part::context).toList());
        return sums.stream().map(sum -> converted(sum, converters)).toList();
    }

    private static ConvertedSum converted(ConversionSum sum, Map<ConversionContext, UnitConverter> converters) {
        Quotient total = Quotient.ZERO;
        boolean complete = true;
        for (ConversionSum.Part part : sum.parts()) {
            Optional<List<ConversionStep>> path = sum.isToConvert(part)
                    ? converters.get(part.context()).path(part.unitId(), sum.toUnitId()) : Optional.of(List.of());
            if (path.isPresent()) {
                total = total.plus(UnitConverter.followExactly(path.get(), part.amount(), BigDecimal.ONE));
            } else {
                complete = false;
            }
        }
        return new ConvertedSum(total.rounded(UnitConverter.AMOUNT_SCALE), complete);
    }

    /**
     * Every unit whose amounts convert into {@code unitId}, for each of these contexts: the unit itself included,
     * active or not, in no particular order. One query per scope and one for the units, however many contexts.
     */
    List<List<Unit>> findEachConvertible(long unitId, List<ConversionContext> contexts) {
        Map<ConversionContext, Set<Long>> convertible = new HashMap<>();
        converters(contexts).forEach((context, converter) ->
                convertible.put(context, converter.unitsConvertibleTo(unitId)));
        List<Unit> found = units.findAllById(convertible.values().stream().flatMap(Set::stream)
                .collect(Collectors.toSet()));
        return contexts.stream().map(context -> found.stream()
                .filter(unit -> convertible.get(context).contains(unit.getId())).toList()).toList();
    }

    /**
     * What a package with one of these barcodes holds, as its own conversion "1 package = content" says (FM-P-4).
     *
     * @return by barcode id; barcodes without such a conversion are missing
     */
    Map<Long, ConversionStep> findPackages(Set<Long> barcodeIds) {
        return barcodeIds.isEmpty() ? Map.of()
                : conversions.findByScopeTypeAndScopeOwnerIdIn(ConversionScope.BARCODE, barcodeIds).stream()
                        .collect(Collectors.toMap(UnitConversion::getScopeOwnerId,
                                UnitConversionResolver::packageStep));
    }

    /** Likewise for every barcode of a product that has such a conversion. */
    List<ConversionStep> findPackagesOfProduct(long productId) {
        return conversions.findByProductBarcodeProductId(productId).stream().map(UnitConversionResolver::packageStep)
                .toList();
    }

    private static ConversionStep packageStep(UnitConversion conversion) {
        return new ConversionStep(candidate(conversion, ResolutionLevel.BARCODE), false);
    }

    /** One converter per different context, with one query per scope however many contexts. */
    private Map<ConversionContext, UnitConverter> converters(List<ConversionContext> contexts) {
        Map<ConversionScope, Map<Long, List<UnitConversion>>> loaded = conversionsOf(contexts);
        return contexts.stream().distinct().collect(Collectors.toMap(Function.identity(),
                context -> UnitConverter.over(candidates(context, level -> loaded.get(level.scope())
                        .getOrDefault(level.ownerId(), List.of())))));
    }

    /** The conversions of every level of the contexts, by scope and owner. */
    private Map<ConversionScope, Map<Long, List<UnitConversion>>> conversionsOf(List<ConversionContext> contexts) {
        Map<ConversionScope, Set<Long>> owners = contexts.stream().flatMap(context -> context.levels().stream())
                .collect(Collectors.groupingBy(ConversionContext.Level::scope,
                        Collectors.mapping(ConversionContext.Level::ownerId, Collectors.toSet())));
        Map<ConversionScope, Map<Long, List<UnitConversion>>> loaded = new EnumMap<>(ConversionScope.class);
        owners.forEach((scope, ids) -> loaded.put(scope, conversions.findByScopeTypeAndScopeOwnerIdIn(scope, ids)
                .stream().collect(Collectors.groupingBy(UnitConversion::getScopeOwnerId))));
        return loaded;
    }

    private static Set<Long> unitIds(List<ConversionQuery> queries) {
        return queries.stream().flatMap(query -> Stream.of(query.fromUnitId(), query.toUnitId()))
                .collect(Collectors.toSet());
    }

    private String productName(ConversionContext context) {
        return context.productId().flatMap(products::findById).map(Product::getName).orElse(NO_PRODUCT);
    }

    /** The conversions of every level of the context, each marked with its level. */
    private List<CandidateConversion> candidates(ConversionContext context) {
        return candidates(context, level ->
                conversions.findByScopeTypeAndScopeOwnerId(level.scope(), level.ownerId()));
    }

    private static List<CandidateConversion> candidates(ConversionContext context,
            Function<ConversionContext.Level, List<UnitConversion>> conversionsOf) {
        List<CandidateConversion> candidates = new ArrayList<>();
        for (ConversionContext.Level level : context.levels()) {
            conversionsOf.apply(level).forEach(conversion -> candidates.add(candidate(conversion, level.level())));
        }
        return candidates;
    }

    private static CandidateConversion candidate(UnitConversion conversion, ResolutionLevel level) {
        Unit from = conversion.getFromUnit();
        Unit to = conversion.getToUnit();
        return new CandidateConversion(conversion.getId(), from.getId(), to.getId(), conversion.getFactor(), level,
                from.getKind().isMeasure() && to.getKind().isMeasure());
    }

    private static Resolution resolution(BigDecimal amount, ConversionOutcome outcome, UnitSummary from,
            UnitSummary to, Map<Long, UnitSummary> summaries) {
        return switch (outcome) {
            case ConversionOutcome.Converted converted -> new Resolution.Resolved(new ConversionResult(amount, from,
                    to, converted.amount(), steps(converted.steps(), summaries)));
            case ConversionOutcome.NoPath _ -> new Resolution.NoPath(from, to);
            case ConversionOutcome.OutOfRange _ -> new Resolution.OutOfRange(from, to);
        };
    }

    private static List<ConversionResult.ResolvedStep> steps(List<ConversionStep> steps,
            Map<Long, UnitSummary> summaries) {
        return steps.stream()
                .map(step -> new ConversionResult.ResolvedStep(summaries.get(step.fromUnitId()),
                        summaries.get(step.toUnitId()), step.conversion().conversionId(), step.conversion().factor(),
                        step.inverse(), step.conversion().level()))
                .toList();
    }

    /** The units on the paths of the outcomes. */
    private Map<Long, UnitSummary> unitsOf(List<ConversionOutcome> outcomes) {
        return summaries(Set.of(), outcomes);
    }

    /** {@code unitIds} and the units on the paths of the outcomes, loaded in one query. */
    private Map<Long, UnitSummary> summaries(Set<Long> unitIds, List<ConversionOutcome> outcomes) {
        Set<Long> all = new HashSet<>(unitIds);
        outcomes.forEach(outcome -> {
            if (outcome instanceof ConversionOutcome.Converted converted) {
                converted.steps().forEach(step -> {
                    all.add(step.fromUnitId());
                    all.add(step.toUnitId());
                });
            }
        });
        if (all.isEmpty()) {
            return Map.of();
        }
        return units.findAllById(all).stream().map(UnitSummary::of)
                .collect(Collectors.toMap(UnitSummary::id, Function.identity()));
    }

    private static void requireFound(List<ConversionQuery> queries, Map<Long, UnitSummary> summaries) {
        List<FieldViolation> violations = new ArrayList<>();
        for (int index = 0; index < queries.size(); index++) {
            ConversionQuery query = queries.get(index);
            if (!summaries.containsKey(query.fromUnitId())) {
                violations.add(new FieldViolation("[" + index + "]." + FROM_FIELD, ErrorCodes.FIELD_UNIT_UNKNOWN));
            }
            if (!summaries.containsKey(query.toUnitId())) {
                violations.add(new FieldViolation("[" + index + "]." + TO_FIELD, ErrorCodes.FIELD_UNIT_UNKNOWN));
            }
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    private static void requireFound(Optional<Unit> from, Optional<Unit> to) {
        List<FieldViolation> violations = new ArrayList<>();
        if (from.isEmpty()) {
            violations.add(new FieldViolation(FROM_FIELD, ErrorCodes.FIELD_UNIT_UNKNOWN));
        }
        if (to.isEmpty()) {
            violations.add(new FieldViolation(TO_FIELD, ErrorCodes.FIELD_UNIT_UNKNOWN));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }
}
