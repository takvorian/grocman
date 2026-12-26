package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** The units a request names by id or abbreviation (API-C-9), read together by {@link UnitService#findReferenced}. */
public final class ReferencedUnits {

    /** A reference of only these digits is an id (API-C-9); an abbreviation may therefore never look like one. */
    private static final Pattern ID_REFERENCE = Pattern.compile("[0-9]+");

    private final Map<Long, Unit> byId;
    private final Map<String, Unit> byAbbreviation;

    private ReferencedUnits(Map<Long, Unit> byId, Map<String, Unit> byAbbreviation) {
        this.byId = byId;
        this.byAbbreviation = byAbbreviation;
    }

    /** At most two queries, however many values. */
    static ReferencedUnits read(Collection<String> values, UnitRepository units) {
        List<String> names = values.stream().map(UniqueNames::displayName).toList();
        List<Long> ids = names.stream().filter(ReferencedUnits::isId).map(ReferencedUnits::id)
                .filter(Objects::nonNull).distinct().toList();
        List<String> abbreviations = names.stream().filter(name -> !name.isEmpty() && !isId(name))
                .map(UniqueNames::comparisonKey).distinct().toList();
        return new ReferencedUnits(
                (ids.isEmpty() ? List.<Unit>of() : units.findAllById(ids)).stream()
                        .collect(Collectors.toMap(Unit::getId, Function.identity())),
                (abbreviations.isEmpty() ? List.<Unit>of() : units.findByNormalizedAbbreviationIn(abbreviations))
                        .stream().collect(Collectors.toMap(Unit::getNormalizedAbbreviation, Function.identity())));
    }

    /** Whether the value is read as an id. */
    static boolean isId(String value) {
        return ID_REFERENCE.matcher(value).matches();
    }

    private static @Nullable Long id(String digits) {
        try {
            return Long.valueOf(digits);
        } catch (NumberFormatException tooLarge) {
            return null;
        }
    }

    /**
     * The unit, also an inactive one: whether it may be used is the caller's decision.
     *
     * @param reference one of the values that were read
     * @return {@code null} after adding {@code REQUIRED} (blank) or {@code UNIT_UNKNOWN} to {@code violations}
     */
    public @Nullable Unit find(UnitReference reference, List<FieldViolation> violations) {
        String value = UniqueNames.displayName(reference.value());
        if (value.isEmpty()) {
            violations.add(new FieldViolation(reference.field(), ErrorCodes.FIELD_REQUIRED));
            return null;
        }
        Unit found = isId(value) ? byId.get(id(value)) : byAbbreviation.get(UniqueNames.comparisonKey(value));
        if (found == null) {
            violations.add(new FieldViolation(reference.field(), ErrorCodes.FIELD_UNIT_UNKNOWN));
        }
        return found;
    }
}
