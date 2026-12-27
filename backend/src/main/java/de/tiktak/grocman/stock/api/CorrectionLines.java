package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.stock.domain.CorrectionDraft;
import de.tiktak.grocman.stock.domain.PurchaseDraft;
import java.util.ArrayList;
import java.util.List;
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

    /** @throws ValidationException 400 {@code REQUIRED}, {@code NOT_APPLICABLE}, {@code POSITIVE} on the lines */
    static List<CorrectionDraft.Line> toDraft(List<CorrectionLineRequest> lines) {
        List<FieldViolation> violations = new ArrayList<>();
        List<CorrectionDraft.Line> drafts = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            CorrectionLineRequest line = lines.get(index);
            List<FieldViolation> found = violationsOf(line, "lines[" + index + "].");
            if (found.isEmpty()) {
                drafts.add(line.stockEntryId() == null ? found(line) : ofEntry(line));
            }
            violations.addAll(found);
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return drafts;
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
        } else if (line.productId() != null) {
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
        return Stream.of(new Property("productId", line.productId()),
                new Property("productBarcodeId", line.productBarcodeId()),
                new Property("locationId", line.locationId()), new Property("stateId", line.stateId()),
                new Property("price", line.price()), new Property("storeId", line.storeId()),
                new Property("purchasedOn", line.purchasedOn()), new Property("opened", line.opened()),
                new Property("containerTypeId", line.containerTypeId()),
                new Property("tareWeight", line.tareWeight()), new Property("note", line.note()),
                new Property("confirmNotFreezable", line.confirmNotFreezable()));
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

    private static CorrectionDraft.Line found(CorrectionLineRequest line) {
        return new CorrectionDraft.Found(new PurchaseDraft.Line(line.productId(), line.productBarcodeId(),
                line.amount(), line.unit(), line.locationId(), line.dueDate(), line.chillFrom(), line.price(),
                line.storeId(), line.purchasedOn(), isTrue(line.opened()), line.containerTypeId(), line.tareWeight(),
                line.note(), isTrue(line.confirmNotFreezable())), line.stateId());
    }
}
