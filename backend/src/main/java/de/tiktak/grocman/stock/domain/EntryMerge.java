package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * What stock entries of one product in one state become when they are poured together (FM-BK-14): the target takes up
 * the others. Of the dates the earliest counts, and one that an entry does not have never displaces one that another
 * has. Container type, tare and note are those of the target (FM-CT-3, FM-CT-4). Store and barcode stay only where all
 * entries agree: the result was not bought at one of several stores, and the package of a barcode says nothing about
 * what came out of another.
 *
 * @param target one of {@code entries}
 * @param location where the result goes
 * @param opened whether the result counts as opened; {@code null}: as soon as one of the entries is. A mixture with an
 *     opened share is opened whatever is asked for ({@link #hasOpened}); one that is opened only by being poured
 *     together gets what an opening gives (FM-BK-10)
 * @param chillFrom as entered; absent: the earliest, or what follows from the due date
 */
record EntryMerge(StockEntry target, List<StockEntry> entries, Location location, @Nullable Boolean opened,
        Patch<LocalDate> chillFrom, PartChange.Rules rules) {

    BigDecimal amount() {
        return entries.stream().map(entry -> entry.getContent().amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Whether it fits the column. */
    boolean isStorable() {
        return EntryContent.isStorable(amount());
    }

    /** Whether some of it takes this way. */
    boolean has(FreezerPassage passage) {
        return entries.stream().anyMatch(entry -> passageOf(entry) == passage);
    }

    /** Whether the price is lost: a mean would invent one for the entries without. */
    boolean isPriceMissing() {
        return priceOfOne() == null && entries.stream().anyMatch(entry -> entry.getContent().pricePerUnit() != null);
    }

    private FreezerPassage passageOf(StockEntry entry) {
        return FreezerPassage.between(entry.getContent().location(), location);
    }

    // --- due date -----------------------------------------------------------------------------------------------

    /** Those the entries have now. */
    List<LocalDate> presentDueDates() {
        return entries.stream().map(entry -> entry.getContent().dueDate()).filter(Objects::nonNull).toList();
    }

    @Nullable LocalDate dueDate(MergeDueDateRule rule) {
        Comparator<LocalDate> order = rule == MergeDueDateRule.EARLIEST ? Comparator.naturalOrder()
                : Comparator.reverseOrder();
        return entries.stream().map(this::proposedDueDate).filter(Objects::nonNull).min(order).orElse(null);
    }

    /** As if the entry were moved to the location of the result (FM-BK-12), so that a mixture obeys the same rules. */
    private @Nullable LocalDate proposedDueDate(StockEntry entry) {
        LocalDate present = entry.getContent().dueDate();
        return rules.useDefaults() ? DueDates.proposal(entry.getProduct().getShelfLife(), present, passageOf(entry),
                isOpened(), openedNow(), rules.day()) : present;
    }

    // --- result -------------------------------------------------------------------------------------------------

    /** Whether one of the entries is opened already. */
    boolean hasOpened() {
        return entries.stream().anyMatch(entry -> entry.getContent().opened());
    }

    private boolean isOpened() {
        return hasOpened() || Boolean.TRUE.equals(opened);
    }

    /** The day of the booking if that is what opens it. */
    private @Nullable LocalDate openedNow() {
        return isOpened() && !hasOpened() ? rules.day() : null;
    }

    private @Nullable BigDecimal priceOfOne() {
        return EntryPrice.mean(entries.stream().map(StockEntry::getContent).map(EntryPrice.Share::of)
                .toList());
    }

    /** The content of the target after the booking; only for an amount that {@link #isStorable}. */
    EntryContent result(@Nullable LocalDate dueDate) {
        EntryContent before = target.getContent();
        ShelfLife shelfLife = target.getProduct().getShelfLife();
        LocalDate purchasedOn = earliest(EntryContent::purchasedOn);
        LocalDate chillDay = chillFrom.orElse(ChillDates.following(shelfLife, earliest(EntryContent::dueDate),
                earliest(EntryContent::chillFrom), purchasedOn, dueDate));
        LocalDate frozenOn = earliest(entries.stream().map(entry ->
                passageOf(entry).frozenOn(entry.getContent().frozenOn(), rules.day())));
        LocalDate openedOn = openedNow() == null ? earliest(EntryContent::openedOn) : openedNow();
        return new EntryContent(amount(), before.state(), location, dueDate, chillDay, purchasedOn, priceOfOne(),
                isOpened(), openedOn, frozenOn, before.containerType(), before.tareWeight(),
                agreed(EntryContent::store), agreed(EntryContent::productBarcodeId));
    }

    private @Nullable LocalDate earliest(Function<EntryContent, @Nullable LocalDate> date) {
        return earliest(entries.stream().map(StockEntry::getContent).map(date));
    }

    private static @Nullable LocalDate earliest(Stream<@Nullable LocalDate> dates) {
        return dates.filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
    }

    private <T> @Nullable T agreed(Function<EntryContent, @Nullable T> property) {
        T ofTarget = property.apply(target.getContent());
        return entries.stream().allMatch(entry -> Objects.equals(property.apply(entry.getContent()), ofTarget))
                ? ofTarget : null;
    }

    /** One row per entry (FM-BK-1): the target first, then the others, which are used up. */
    List<EntryChange> toChanges(EntryContent result) {
        List<EntryChange> changes = new ArrayList<>();
        changes.add(new EntryChange.Change(target, result, null));
        entries.stream().filter(entry -> !entry.equals(target)).forEach(entry -> changes.add(new EntryChange.Change(
                entry, entry.getContent().withAmount(BigDecimal.ZERO), null)));
        return changes;
    }
}
