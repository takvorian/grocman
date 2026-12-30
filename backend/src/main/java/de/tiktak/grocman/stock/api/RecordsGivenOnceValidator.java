package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.common.validation.FieldCode;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.LinkedHashMap;
import java.util.Map;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/** Checks {@link RecordsGivenOnce}. */
public class RecordsGivenOnceValidator implements ConstraintValidator<RecordsGivenOnce, LineOfRecords> {

    private static final String NOT_NULL = ErrorCodes.constraintCode("NotNull");

    @Override
    public boolean isValid(LineOfRecords line, ConstraintValidatorContext context) {
        Map<String, String> codes = codesOf(line);
        HibernateConstraintValidatorContext violations = context.unwrap(HibernateConstraintValidatorContext.class);
        violations.disableDefaultConstraintViolation();
        codes.forEach((property, code) -> violations.withDynamicPayload(new FieldCode(code))
                .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode(property).addConstraintViolation());
        return codes.isEmpty();
    }

    /** The code by the property it is reported at. */
    private static Map<String, String> codesOf(LineOfRecords line) {
        Map<String, String> codes = new LinkedHashMap<>();
        if (line instanceof CorrectionLineRequest correction && !correction.isFound()) {
            return codes; // of a stock entry, or of nothing at all: CorrectionLines
        }
        if (line.productId() == null && line.productName() == null) {
            codes.put(LineNames.PRODUCT_ID, NOT_NULL);
        }
        check(LineNames.PRODUCT_NAME, line.productName(), line.productId(), codes);
        check(LineNames.UNIT_NAME, line.unitName(), line.unit(), codes);
        check(LineNames.LOCATION_NAME, line.locationName(), line.locationId(), codes);
        check(LineNames.STORE_NAME, line.storeName(), line.storeId(), codes);
        return codes;
    }

    private static void check(String property, @Nullable String name, @Nullable Object replaced,
            Map<String, String> codes) {
        if (name != null && replaced != null) {
            codes.put(property, ErrorCodes.FIELD_NOT_APPLICABLE);
        } else if (name != null && UniqueNames.displayName(name).isEmpty()) {
            codes.put(property, ErrorCodes.FIELD_REQUIRED);
        }
    }
}
