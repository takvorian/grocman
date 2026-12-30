package de.tiktak.grocman.importing.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * Columns of Grocy's products without a counterpart in GrocMan (FM-IMP-3): the log names each of them once, with the
 * number of products where it says something; label {@code server.import.droppedField.<VALUE>}.
 */
enum DroppedField {

    QU_ID_PRICE("qu_id_purchase", null),
    NO_OWN_STOCK(null, BigDecimal.ZERO),
    DISABLE_OPEN(null, BigDecimal.ZERO),
    CUMULATE_MIN_STOCK_AMOUNT_OF_SUB_PRODUCTS(null, BigDecimal.ZERO),
    HIDE_ON_STOCK_OVERVIEW(null, BigDecimal.ZERO),
    QUICK_OPEN_AMOUNT(null, BigDecimal.ONE),
    DEFAULT_PURCHASE_PRICE_TYPE(null, BigDecimal.ONE),
    DEFAULT_STOCK_LABEL_TYPE(null, BigDecimal.ZERO),
    AUTO_REPRINT_STOCK_LABEL(null, BigDecimal.ZERO);

    private final @Nullable String sameAs;
    private final @Nullable BigDecimal preset;

    /**
     * @param sameAs the column whose value Grocy gives it by itself
     * @param preset the value Grocy gives it by itself otherwise
     */
    DroppedField(@Nullable String sameAs, @Nullable BigDecimal preset) {
        this.sameAs = sameAs;
        this.preset = preset;
    }

    /** Its name in Grocy. */
    String column() {
        return name().toLowerCase(Locale.ROOT);
    }

    private boolean saysSomething(GrocyRow row) {
        BigDecimal value = row.number(column());
        BigDecimal byItself = sameAs == null ? preset : row.number(sameAs);
        return value != null && byItself != null && value.compareTo(byItself) != 0;
    }

    static void sayAll(List<GrocyRow> rows, StageReport report) {
        for (DroppedField field : values()) {
            long products = rows.stream().filter(field::saysSomething).count();
            if (products > 0) {
                report.say(ImportEntity.PRODUCT, ImportMessageCode.FIELD_DROPPED,
                        ImportArgument.key("server.import.droppedField." + field.name()),
                        ImportArgument.number(products));
            }
        }
    }
}
