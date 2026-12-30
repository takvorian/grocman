package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.stock.domain.CorrectionDraft;
import de.tiktak.grocman.stock.domain.EmptyField;
import de.tiktak.grocman.stock.domain.EmptyFields;
import de.tiktak.grocman.stock.domain.FieldPaths;
import de.tiktak.grocman.stock.domain.PurchaseDraft;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** Tells the two kinds of lines of a correction apart (FM-BK-16) and refuses what does not belong to a kind. */
final class CorrectionLines {

    private static final String UNIT = "unit";
    private static final String VERSION = "version";
    /** Field code of {@code @Positive}, which counts for stock that was found only. */
    private static final String NOT_POSITIVE = ErrorCodes.constraintCode("Positive");

    private CorrectionLines() {
    }

    /**
     * One per line; {@code REQUIRED}, {@code NOT_APPLICABLE} and {@code POSITIVE} make it a
     * {@link CorrectionDraft.Invalid}, because a closed entry is reported before them. Names are looked up only when no
     * line is invalid; one that names no record makes the found stock {@link CorrectionDraft.Unresolved}.
     */
    static List<CorrectionDraft.Line> toDraft(List<CorrectionLineRequest> lines, LineNames names) {
        List<List<FieldViolation>> violations = IntStream.range(0, lines.size())
                .mapToObj(index -> violationsOf(lines.get(index), FieldPaths.line(index))).toList();
        boolean valid = violations.stream().allMatch(List::isEmpty);
        Iterator<CorrectionDraft.Line> found = valid ? found(lines, names).iterator() : Collections.emptyIterator();
        List<CorrectionDraft.Line> drafts = new ArrayList<>();
        for (CorrectionLineRequest line : lines) {
            List<FieldViolation> ofLine = violations.get(drafts.size());
            if (line.stockEntryId() == null) {
                drafts.add(valid ? found.next() : new CorrectionDraft.Invalid(null, ofLine));
            } else {
                drafts.add(ofLine.isEmpty() ? ofEntry(line)
                        : new CorrectionDraft.Invalid(line.stockEntryId(), ofLine));
            }
        }
        return drafts;
    }

    /** The lines of stock that was found, in their order. */
    private static List<CorrectionDraft.Line> found(List<CorrectionLineRequest> lines, LineNames names) {
        List<Integer> indexes = IntStream.range(0, lines.size()).filter(index -> lines.get(index).isFound()).boxed()
                .toList();
        try {
            Iterator<LineNames.Ids> ids = names.resolve(indexes.stream()
                    .map(index -> LineNames.Given.at(index, lines.get(index))).toList()).iterator();
            return indexes.stream().map(index -> found(lines.get(index), ids.next())).toList();
        } catch (BusinessRuleException unresolved) {
            return Collections.nCopies(indexes.size(), new CorrectionDraft.Unresolved(unresolved));
        }
    }

    /** A property of a request with its value. */
    private record Property(String name, @Nullable Object value) {
    }

    private static List<FieldViolation> violationsOf(CorrectionLineRequest line, String path) {
        List<FieldViolation> violations = new ArrayList<>();
        if (line.stockEntryId() != null) {
            require(path + VERSION, line.version(), violations);
            if (line.amount() != null || line.unit() != null) {
                require(path + "amount", line.amount(), violations);
                require(path + UNIT, line.unit(), violations);
            }
            refuse(path, onlyOfFoundStock(line), violations);
            refuse(path, clearedAndGiven(line), violations);
        } else if (line.isFound()) {
            if (line.amount() != null && line.amount().signum() == 0) {
                violations.add(new FieldViolation(path + "amount", NOT_POSITIVE));
            }
            refuse(path, onlyOfEntries(line), violations);
        } else {
            violations.add(new FieldViolation(path + "stockEntryId", ErrorCodes.FIELD_REQUIRED));
        }
        return violations;
    }

    private static void require(String field, @Nullable Object value, List<FieldViolation> violations) {
        if (value == null) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_REQUIRED));
        }
    }

    private static void refuse(String path, Stream<Property> properties, List<FieldViolation> violations) {
        properties.filter(property -> property.value() != null).forEach(property ->
                violations.add(new FieldViolation(path + property.name(), ErrorCodes.FIELD_NOT_APPLICABLE)));
    }

    private static Stream<Property> onlyOfFoundStock(CorrectionLineRequest line) {
        return Stream.of(new Property(LineNames.PRODUCT_ID, line.productId()),
                new Property(LineNames.PRODUCT_NAME, line.productName()),
                new Property(LineNames.UNIT_NAME, line.unitName()),
                new Property(LineNames.LOCATION_NAME, line.locationName()),
                new Property(LineNames.STORE_NAME, line.storeName()),
                new Property("productBarcodeId", line.productBarcodeId()),
                new Property("locationId", line.locationId()), new Property("stateId", line.stateId()),
                new Property("price", line.price()), new Property("storeId", line.storeId()),
                new Property("purchasedOn", line.purchasedOn()), new Property("opened", line.opened()),
                new Property("containerTypeId", line.containerTypeId()),
                new Property("tareWeight", line.tareWeight()), new Property("note", line.note()),
                new Property("leaveEmpty", namesAField(line.leaveEmpty()) ? line.leaveEmpty() : null),
                new Property("confirmNotFreezable", line.confirmNotFreezable()));
    }

    /** An empty list says nothing, so a client may always send it. */
    private static boolean namesAField(@Nullable List<EmptyField> leaveEmpty) {
        return leaveEmpty != null && !leaveEmpty.isEmpty();
    }

    private static Stream<Property> onlyOfEntries(CorrectionLineRequest line) {
        return Stream.of(new Property(VERSION, line.version()), new Property("clearDueDate", line.clearDueDate()),
                new Property("clearChillFrom", line.clearChillFrom()));
    }

    private static Stream<Property> clearedAndGiven(CorrectionLineRequest line) {
        return Stream.of(
                new Property("clearDueDate", isTrue(line.clearDueDate()) ? line.dueDate() : null),
                new Property("clearChillFrom", isTrue(line.clearChillFrom()) ? line.chillFrom() : null));
    }

    private static boolean isTrue(@Nullable Boolean flag) {
        return Boolean.TRUE.equals(flag);
    }

    private static CorrectionDraft.Line ofEntry(CorrectionLineRequest line) {
        return new CorrectionDraft.OfEntry(line.stockEntryId(), line.version(), line.amount(), line.unit(),
                line.dueDate(), isTrue(line.clearDueDate()), line.chillFrom(), isTrue(line.clearChillFrom()));
    }

    private static CorrectionDraft.Line found(CorrectionLineRequest line, LineNames.Ids ids) {
        return new CorrectionDraft.Found(new PurchaseDraft.Line(ids.productId(), line.productBarcodeId(),
                line.amount(), ids.unit(), ids.locationId(), line.dueDate(), line.chillFrom(), line.price(),
                ids.storeId(), line.purchasedOn(), isTrue(line.opened()), line.containerTypeId(), line.tareWeight(),
                line.note(), isTrue(line.confirmNotFreezable()), EmptyFields.of(line.leaveEmpty())),
                line.stateId());
    }
}
