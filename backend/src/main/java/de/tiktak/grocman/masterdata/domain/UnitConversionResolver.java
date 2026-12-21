package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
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

    private final UnitConversionRepository conversions;
    private final UnitRepository units;

    UnitConversionResolver(UnitConversionRepository conversions, UnitRepository units) {
        this.conversions = conversions;
        this.units = units;
    }

    /**
     * Converts {@code amount} from one unit to another with its calculation path.
     *
     * @param amount fits an amount ({@code DECIMAL(15,4)}); may be negative or 0
     * @throws ValidationException 400 {@code UNIT_UNKNOWN} on {@value #FROM_FIELD}/{@value #TO_FIELD}
     * @throws BusinessRuleException 422 {@code CONVERSION_NOT_FOUND} (arguments: the names of both units) when no
     *     chain of conversions connects the units, {@code CONVERSION_OUT_OF_RANGE} when the result cannot be stored as
     *     an amount
     */
    @Transactional(readOnly = true)
    public ConversionResult resolve(BigDecimal amount, long fromUnitId, long toUnitId, ConversionContext context) {
        Optional<Unit> from = units.findById(fromUnitId);
        Optional<Unit> to = units.findById(toUnitId);
        requireFound(from, to);
        ConversionOutcome outcome = UnitConverter.convert(amount, fromUnitId, toUnitId, candidates(context));
        return switch (outcome) {
            case ConversionOutcome.Converted converted -> result(amount, from.get(), to.get(), converted);
            case ConversionOutcome.NoPath _ -> throw new BusinessRuleException(ErrorCodes.CONVERSION_NOT_FOUND,
                    from.get().getName(), to.get().getName());
            case ConversionOutcome.OutOfRange _ -> throw new BusinessRuleException(
                    ErrorCodes.CONVERSION_OUT_OF_RANGE, from.get().getName(), to.get().getName());
        };
    }

    /** The conversions of every level of the context, each marked with its level. */
    private List<CandidateConversion> candidates(ConversionContext context) {
        List<CandidateConversion> candidates = new ArrayList<>();
        for (ConversionContext.Level level : context.levels()) {
            conversions.findByScopeTypeAndScopeOwnerId(level.scope(), level.ownerId()).forEach(conversion ->
                    candidates.add(new CandidateConversion(conversion.getId(), conversion.getFromUnit().getId(),
                            conversion.getToUnit().getId(), conversion.getFactor(), level.level())));
        }
        return candidates;
    }

    private ConversionResult result(BigDecimal amount, Unit from, Unit to, ConversionOutcome.Converted converted) {
        Set<Long> unitIds = new HashSet<>();
        converted.steps().forEach(step -> {
            unitIds.add(step.fromUnitId());
            unitIds.add(step.toUnitId());
        });
        Map<Long, UnitSummary> summaries = units.findAllById(unitIds).stream().map(UnitSummary::of)
                .collect(Collectors.toMap(UnitSummary::id, Function.identity()));
        List<ConversionResult.ResolvedStep> steps = converted.steps().stream()
                .map(step -> new ConversionResult.ResolvedStep(summaries.get(step.fromUnitId()),
                        summaries.get(step.toUnitId()), step.conversion().conversionId(), step.conversion().factor(),
                        step.inverse(), step.conversion().level()))
                .toList();
        return new ConversionResult(amount, UnitSummary.of(from), UnitSummary.of(to), converted.amount(), steps);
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
