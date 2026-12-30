package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.State;
import de.tiktak.grocman.masterdata.domain.Store;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Everything a booking can change about a stock entry (FM-S-1). A booking row keeps it as it was before and after the
 * booking, which is what a reversal restores (FM-BK-3): a field a new booking type changes belongs in here.
 *
 * @param amount in the stock unit of the product (FM-U-5), not negative
 * @param state {@code null}: fresh (FM-ST-2)
 * @param dueDate {@code null}: never expires (D35)
 * @param chillFrom day from which the entry must be chilled (FM-CH-1)
 * @param pricePerUnit price of one stock unit as a step of a calculation, see {@link EntryPrice}
 * @param tareWeight in grams (FM-CT-2)
 * @param store where it was bought
 * @param productBarcodeId the barcode it was bought with, information only; the database empties it when the barcode is
 *     deleted. That happens with the product locked, so whoever writes an entry locks its product first
 */
@Embeddable
public record EntryContent(
        @Column(nullable = false, precision = 15, scale = EntryContent.AMOUNT_SCALE) BigDecimal amount,
        @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "state_id") @Nullable State state,
        @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "location_id") Location location,
        @Nullable LocalDate dueDate,
        @Nullable LocalDate chillFrom,
        @Nullable LocalDate purchasedOn,
        @Column(precision = EntryPrice.PRECISION, scale = EntryPrice.SCALE) @Nullable BigDecimal pricePerUnit,
        @Column(nullable = false) boolean opened,
        @Nullable LocalDate openedOn,
        @Nullable LocalDate frozenOn,
        @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "container_type_id")
        @Nullable ContainerType containerType,
        @Column(precision = 15, scale = EntryContent.AMOUNT_SCALE) @Nullable BigDecimal tareWeight,
        @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "store_id") @Nullable Store store,
        @Nullable Long productBarcodeId) {

    /** Decimal places of amounts and weights ({@code DECIMAL(15,4)}). */
    static final int AMOUNT_SCALE = 4;
    /** Their places before the decimal point. */
    static final int AMOUNT_INTEGER_DIGITS = 11;

    public EntryContent {
        amount = stored(amount);
        tareWeight = stored(tareWeight);
    }

    /** Whether a calculated amount fits its column. */
    static boolean isStorable(BigDecimal amount) {
        return amount.precision() - amount.scale() <= AMOUNT_INTEGER_DIGITS;
    }

    private static @Nullable BigDecimal stored(@Nullable BigDecimal value) {
        return value == null ? null : value.setScale(AMOUNT_SCALE, RoundingMode.UNNECESSARY);
    }

    EntryContent withAmount(BigDecimal newAmount) {
        return new EntryContent(newAmount, state, location, dueDate, chillFrom, purchasedOn, pricePerUnit, opened,
                openedOn, frozenOn, containerType, tareWeight, store, productBarcodeId);
    }

    EntryContent withPricePerUnit(@Nullable BigDecimal newPrice) {
        return new EntryContent(amount, state, location, dueDate, chillFrom, purchasedOn, newPrice, opened,
                openedOn, frozenOn, containerType, tareWeight, store, productBarcodeId);
    }

    EntryContent withDates(@Nullable LocalDate newDueDate, @Nullable LocalDate newChillFrom) {
        return new EntryContent(amount, state, location, newDueDate, newChillFrom, purchasedOn, pricePerUnit, opened,
                openedOn, frozenOn, containerType, tareWeight, store, productBarcodeId);
    }

    EntryContent withContainer(@Nullable ContainerType newType, @Nullable BigDecimal newTare) {
        return new EntryContent(amount, state, location, dueDate, chillFrom, purchasedOn, pricePerUnit, opened,
                openedOn, frozenOn, newType, newTare, store, productBarcodeId);
    }

    /**
     * What a reversal makes of an entry that now has this content (FM-BK-3): the content before the booking. The
     * container type and the tare can be changed without a booking (FM-S-2); where the booking left both alone, such a
     * change stays, and where it changed one of them, both come back.
     *
     * @param before the content before the booking that is reversed
     * @param after the content after it
     */
    EntryContent restored(EntryContent before, EntryContent after) {
        return before.hasContainerOf(after) ? before.withContainer(containerType, tareWeight) : before;
    }

    /** Container type and tare belong together: a tare is one of its container (FM-CT-2). */
    private boolean hasContainerOf(EntryContent other) {
        return Objects.equals(containerType, other.containerType) && Objects.equals(tareWeight, other.tareWeight);
    }
}
