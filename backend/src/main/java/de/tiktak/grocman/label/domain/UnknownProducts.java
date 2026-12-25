package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.ProductLabel;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Products of a request that do not exist, each reported at its item. */
final class UnknownProducts {

    private UnknownProducts() {
    }

    /** {@code UNKNOWN_ID} on {@code items[i].productId} for every item whose product is not among {@code known}. */
    static List<FieldViolation> violations(List<PrintItem> items, Map<Long, ProductLabel> known) {
        return IntStream.range(0, items.size()).filter(index -> !known.containsKey(items.get(index).productId()))
                .mapToObj(index -> new FieldViolation("items[" + index + "].productId", ErrorCodes.FIELD_UNKNOWN_ID))
                .toList();
    }
}
