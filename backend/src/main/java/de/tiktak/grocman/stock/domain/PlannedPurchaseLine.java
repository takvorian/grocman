package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductBarcode;
import de.tiktak.grocman.masterdata.domain.State;
import de.tiktak.grocman.masterdata.domain.Store;
import de.tiktak.grocman.masterdata.domain.Unit;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A line of a purchase with its proposals filled in (FM-BK-7). In a preview amount, unit, location and
 * {@code stockAmount} may still be missing; before booking {@link PurchasePlanner} has required them.
 *
 * @param stockAmount the amount in the stock unit; {@code null} without an amount
 */
record PlannedPurchaseLine(Product product, @Nullable ProductBarcode barcode, @Nullable BigDecimal amount,
        @Nullable Unit unit, @Nullable BigDecimal stockAmount, @Nullable Location location,
        @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom, @Nullable LocalDate purchasedOn,
        @Nullable BigDecimal price, @Nullable Store store, @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn,
        @Nullable ContainerType containerType, @Nullable BigDecimal tareWeight, @Nullable String note) {

    boolean isConvertible() {
        return amount != null && unit != null;
    }

    PlannedPurchaseLine withStockAmount(@Nullable BigDecimal converted) {
        return new PlannedPurchaseLine(product, barcode, amount, unit, converted, location, dueDate, chillFrom,
                purchasedOn, price, store, openedOn, frozenOn, containerType, tareWeight, note);
    }

    PlannedPurchaseLine withUnit(Unit other) {
        return new PlannedPurchaseLine(product, barcode, amount, other, stockAmount, location, dueDate, chillFrom,
                purchasedOn, price, store, openedOn, frozenOn, containerType, tareWeight, note);
    }

    @Nullable BigDecimal pricePerUnit() {
        return stockAmount == null ? null : EntryPrice.perUnit(price, stockAmount);
    }

    /** FM-BK-7: always an entry of its own. */
    EntryChange toChange() {
        return toChange(null);
    }

    /** Likewise in a state: only an entry that was found has one (FM-BK-16). */
    EntryChange toChange(@Nullable State state) {
        EntryContent content = new EntryContent(stockAmount, state, location, dueDate, chillFrom, purchasedOn,
                pricePerUnit(), openedOn != null, openedOn, frozenOn, containerType, tareWeight,
                store, barcode == null ? null : barcode.getId());
        return new EntryChange.Create(new NewStockEntry(product, content, note, null), null,
                new EnteredAmount(amount, unit));
    }
}
