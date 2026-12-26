package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The limits of single values (length, digits, range, required), which the requests of the API declare. The CSV import
 * has no request and asks for them here, so that they are written once.
 */
public interface ProductFieldLimits {

    /**
     * What is wrong with this value.
     *
     * @param field as the requests name it, e.g. {@code minStockAmount} or {@code nutrition.fat}
     */
    List<FieldViolation> violations(String field, @Nullable Object value);
}
