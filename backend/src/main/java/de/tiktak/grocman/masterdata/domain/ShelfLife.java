package de.tiktak.grocman.masterdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.jspecify.annotations.Nullable;

/**
 * How long a product keeps (FM-P) and when it must be chilled (FM-CH-1). Days are whole and not negative; {@code null}
 * means "no proposal".
 *
 * @param defaultDueDays proposed due date: days after the purchase (FM-BK-7)
 * @param dueDaysAfterOpen days it keeps once opened (FM-BK-10)
 * @param dueDaysAfterFreezing days it keeps in a freezer (FM-BK-12)
 * @param dueDaysAfterThawing days it keeps once thawed (FM-BK-12)
 * @param chillDays days of {@code chillMode}; required unless that is {@code NONE}, without effect then
 */
@Embeddable
public record ShelfLife(
        @Enumerated(EnumType.STRING) @Column(nullable = false, length = ShelfLife.ENUM_LENGTH) DueType dueType,
        @Nullable Integer defaultDueDays,
        @Nullable Integer dueDaysAfterOpen,
        @Nullable Integer dueDaysAfterFreezing,
        @Nullable Integer dueDaysAfterThawing,
        @Enumerated(EnumType.STRING) @Column(nullable = false, length = ShelfLife.ENUM_LENGTH) ChillMode chillMode,
        @Nullable Integer chillDays) {

    /** Largest number of days: a hundred years, so that every proposed date can be stored. */
    public static final int MAX_DAYS = 36_500;
    static final int ENUM_LENGTH = 30;
}
