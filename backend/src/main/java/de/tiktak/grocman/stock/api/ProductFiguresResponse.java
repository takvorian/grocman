package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.ProductStockResponse;
import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.StockAmountResponse;
import de.tiktak.grocman.common.api.UnitAmount;
import de.tiktak.grocman.common.api.UnitRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The key figures of a product (W04.2). */
public record ProductFiguresResponse(Ref product, ProductStockResponse stock,
        StockFiguresResponse stockFigures,
        @Schema(description = "Absent: the user has no MASTERDATA_READ, which the price history needs.")
        @Nullable AveragePriceResponse averagePrice,
        @Schema(description = "Absent: never bought, or every purchase was reversed.")
        @Nullable LastPurchaseResponse lastPurchase,
        UsageResponse usage) {

    /** What the entries in stock are, beside their amounts (W04.1); used-up ones are not among them. */
    public record StockFiguresResponse(
            @Schema(description = "How many entries are in stock, unlike usage.stockEntries of the product, which "
                    + "counts the used-up ones too.") Integer entries,
            @Schema(description = "How much of stock.stockAmount is opened; 0: nothing.")
            StockAmountResponse openedAmount,
            @Schema(description = "As in the totals of the stock overview: added up exactly, rounded once to 4 places. "
                    + "An entry without a price of its own counts with the last known price of the product, without "
                    + "one with 0. Absent: there is stock, but no price is known for any of it.")
            @Nullable BigDecimal value,
            @Schema(description = "How many of the entries count with the last known price of the product: above 0 the "
                    + "value is partly an estimate.") Long entriesAtLastPrice,
            @Schema(description = "How many of the entries count with 0 because no price is known: above 0 the value "
                    + "is incomplete. A price of 0 is a price.") Long entriesWithoutPrice) {
    }

    /** The mean of the price history, the same as its statistics.mean without parameters (FM-PR-6). */
    public record AveragePriceResponse(
            @Schema(description = "First day of the period, by the setting shopping.priceHistoryPeriod; absent: no "
                    + "beginning.") @Nullable LocalDate from,
            @Schema(description = "Last day of the period: today.") LocalDate to,
            @Schema(description = "The stock unit the price is for.") UnitRef unit,
            @Schema(description = "Price of one unit, the unweighted mean rounded once to 4 places. Absent: no price "
                    + "counts in the period, as always for a dish.") @Nullable BigDecimal price,
            @Schema(description = "How many prices count.") Integer count,
            @Schema(description = "How many prices of the period do not count because they were recorded in an "
                    + "earlier stock unit that does not convert, or are too small or too large to be shown.")
            Integer notComparable,
            @Schema(description = "The price to show. Absent: no price counts.")
            @Nullable ReadablePriceResponse readable) {
    }

    /** The mean in a unit it can be read in; no client chooses one or converts the price. */
    public record ReadablePriceResponse(
            @Schema(description = "The mean per unit, calculated from what was paid and rounded once to 4 places.")
            BigDecimal price,
            @Schema(description = "The stock unit, unless a price of the period, counted or excluded, is above 0 and "
                    + "below 0.10 per stock unit: then the active unit of the same kind (WEIGHT or VOLUME) that a "
                    + "global conversion makes exactly 1,000 times as large, if there is one (kg for g).")
            UnitRef unit,
            @Schema(description = "How many prices count. It can be more than count: a price too small to be shown "
                    + "per g can be shown per kg.") Integer count) {
    }

    /** The purchase with the latest day; the lines of one booking with the same day and store are one purchase. */
    public record LastPurchaseResponse(Long transactionId, LocalDate date,
            @Schema(description = "Absent: not known.") @Nullable Ref store,
            @Schema(description = "In the stock unit the product had then, which may be another one than today's.")
            UnitAmount amount,
            @Schema(description = "What the whole amount cost, rounded once to 4 places. Absent: no price was "
                    + "entered, or not for all of it.") @Nullable BigDecimal price) {
    }

    /** What was used up in the last 30 days; reversed bookings count nowhere. */
    public record UsageResponse(
            @Schema(description = "First day, in the time zone of the installation.") LocalDate from,
            @Schema(description = "Last day: today.") LocalDate to,
            @Schema(description = "Booked as consumption.") UsedAmountResponse consumption,
            @Schema(description = "Booked as spoilage; not part of consumption.") UsedAmountResponse spoilage) {
    }

    /** An amount that was used up. */
    public record UsedAmountResponse(
            @Schema(description = "In the present stock unit, rounded once to 4 places; 0: nothing was booked. Absent: "
                    + "all of it stands in notConverted.") @Nullable UnitAmount amount,
            @Schema(description = "What was booked in an earlier stock unit, by unit, if it has no conversion into the "
                    + "present one or if all of it together would be rounded to 0 there. It is "
                    + "not part of amount: show it beside it. Empty: amount is complete.")
            List<UnitAmount> notConverted) {
    }
}
