package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * How long a product keeps (FM-P) and when it must be chilled (FM-CH-1). Days are whole and not negative; {@code null}
 * means "no proposal".
 *
 * @param neverExpires the product keeps without limit (FM-P, D35): its stock gets no due date, so none of the days
 *     until one and no chill mode that counts back from one is possible; {@code dueType} then has no effect
 * @param defaultDueDays proposed due date: days after the purchase (FM-BK-7)
 * @param dueDaysAfterOpen days it keeps once opened (FM-BK-10)
 * @param dueDaysAfterFreezing days it keeps in a freezer (FM-BK-12)
 * @param dueDaysAfterThawing days it keeps once thawed (FM-BK-12)
 * @param chillDays days of {@code chillMode}; required unless that is {@code NONE}, without effect then
 */
@Embeddable
public record ShelfLife(
        @Enumerated(EnumType.STRING) @Column(nullable = false, length = ShelfLife.ENUM_LENGTH) DueType dueType,
        @Column(nullable = false) boolean neverExpires,
        @Nullable Integer defaultDueDays,
        @Nullable Integer dueDaysAfterOpen,
        @Nullable Integer dueDaysAfterFreezing,
        @Nullable Integer dueDaysAfterThawing,
        @Enumerated(EnumType.STRING) @Column(nullable = false, length = ShelfLife.ENUM_LENGTH) ChillMode chillMode,
        @Nullable Integer chillDays) {

    /** Largest number of days: a hundred years, so that every proposed date can be stored. */
    public static final int MAX_DAYS = 36_500;
    static final int ENUM_LENGTH = 30;
    /** What a new product gets when nothing else is said (FM-P-1). */
    static final ShelfLife DEFAULT = new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, ChillMode.NONE,
            null);

    /**
     * Every violated rule: {@code NEVER_EXPIRES} on what needs a due date (D35; the chill mode
     * {@code DAYS_AFTER_PURCHASE} does not), {@code NOT_NULL} on the missing days of a chill mode (FM-CH-1), unless
     * that mode is refused itself.
     */
    List<FieldViolation> violations() {
        List<FieldViolation> violations = new ArrayList<>();
        boolean chillModeRefused = neverExpires && chillMode == ChillMode.DAYS_BEFORE_DUE;
        if (neverExpires) {
            refuse("defaultDueDays", defaultDueDays != null, violations);
            refuse("dueDaysAfterOpen", dueDaysAfterOpen != null, violations);
            refuse("dueDaysAfterFreezing", dueDaysAfterFreezing != null, violations);
            refuse("dueDaysAfterThawing", dueDaysAfterThawing != null, violations);
            refuse("chillMode", chillModeRefused, violations);
        }
        if (chillMode != ChillMode.NONE && chillDays == null && !chillModeRefused) {
            violations.add(new FieldViolation("chillDays", ErrorCodes.FIELD_NOT_NULL));
        }
        return violations;
    }

    private static void refuse(String field, boolean given, List<FieldViolation> violations) {
        if (given) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_NEVER_EXPIRES));
        }
    }
}
