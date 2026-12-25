package de.tiktak.grocman.label.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.label.domain.LabelLayout;
import de.tiktak.grocman.label.domain.LabelSpec;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/label-formats/{id}} (W27.5): replaces every value; lengths in millimetres.
 *
 * @param qrSize edge length of the code without its quiet zone (FM-QR-6)
 * @param textLines most lines of text (FM-QR-3)
 * @param fontSize in points
 * @param showBorder prints a frame along the edge of every label (cut lines)
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record LabelFormatUpdateRequest(
        @Schema(maxLength = NamedRecord.NAME_MAX_LENGTH, description = NameLength.RULE) @NotNull String name,
        @NotNull @DecimalMin(LabelSpec.MIN_PAGE_SIDE) @DecimalMax(LabelSpec.MAX_PAGE_SIDE) @Amount
        BigDecimal pageWidth,
        @NotNull @DecimalMin(LabelSpec.MIN_PAGE_SIDE) @DecimalMax(LabelSpec.MAX_PAGE_SIDE) @Amount
        BigDecimal pageHeight,
        @NotNull @PositiveOrZero @Amount BigDecimal marginTop,
        @NotNull @PositiveOrZero @Amount BigDecimal marginLeft,
        @NotNull @Min(1) @Max(LabelSpec.MAX_COLUMNS) Integer columns,
        @NotNull @Min(1) @Max(LabelSpec.MAX_ROWS) Integer rows,
        @NotNull @Positive @Amount BigDecimal labelWidth,
        @NotNull @Positive @Amount BigDecimal labelHeight,
        @NotNull @PositiveOrZero @Amount BigDecimal gapHorizontal,
        @NotNull @PositiveOrZero @Amount BigDecimal gapVertical,
        @NotNull @DecimalMin(LabelSpec.MIN_QR_SIZE) @Amount BigDecimal qrSize,
        @NotNull @Min(1) @Max(LabelSpec.MAX_TEXT_LINES) Integer textLines,
        @NotNull @DecimalMin(LabelSpec.MIN_FONT_SIZE) @DecimalMax(LabelSpec.MAX_FONT_SIZE) @Amount
        BigDecimal fontSize,
        @NotNull LabelLayout layout, @NotNull Boolean showBorder, @NotNull Boolean active,
        @Nullable Long version) {
}
