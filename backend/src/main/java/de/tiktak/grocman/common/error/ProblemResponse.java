package de.tiktak.grocman.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Error body of every failed request (API-C-5): RFC 9457 problem details, media type {@code application/problem+json},
 * with the extension members {@code code} and, for {@code VALIDATION_FAILED}, {@code errors}.
 */
@Schema(name = "Problem", description = "RFC 9457 problem details with a stable error code (API-C-5).")
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProblemResponse(
        @Schema(description = "Problem type URI; always about:blank, use code instead.") String type,
        @Schema(description = "HTTP reason phrase.") @Nullable String title,
        @Schema(description = "HTTP status code.") int status,
        @Schema(description = "Explanation in the language of Accept-Language.") String detail,
        @Schema(description = "Path of the request.") String instance,
        @Schema(description = "Stable error code, see ErrorCodes.", example = "VALIDATION_FAILED") String code,
        @Schema(description = "Invalid fields; only for VALIDATION_FAILED.") @Nullable List<FieldErrorResponse> errors) {

    /** Problem type used for all problems; clients distinguish problems by {@code code}. */
    public static final String TYPE = "about:blank";

    /** One invalid field. */
    @Schema(name = "FieldError", description = "One invalid field of a VALIDATION_FAILED problem.")
    public record FieldErrorResponse(
            @Schema(description = "Path of the field, e.g. items[0].amount.") String field,
            @Schema(description = "Stable field error code, e.g. NOT_BLANK.") String code,
            @Schema(description = "Explanation in the language of Accept-Language.") String message) {
    }
}
