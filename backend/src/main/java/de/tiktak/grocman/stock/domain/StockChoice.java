package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * Chooses the entries a withdrawal takes from, "use first" (FM-S-4), and remembers what is left of them, so that the
 * lines of one request never count the same stock twice.
 */
final class StockChoice {

    /**
     * FM-S-4: opened entries, then the earliest due date (none comes last: it never expires), then the oldest purchase
     * (an unknown date comes last: nothing says that the entry is old), then the smallest id.
     */
    static final Comparator<StockEntry> USE_FIRST = Comparator
            .comparing((StockEntry entry) -> !entry.getContent().opened())
            .thenComparing(earliest(EntryContent::dueDate))
            .thenComparing(earliest(EntryContent::purchasedOn))
            .thenComparing(StockEntry::getId);

    private final List<StockEntry> entries;
    private final Map<Long, BigDecimal> left = new HashMap<>();

    /** @param entries closed ones are never chosen */
    StockChoice(Collection<StockEntry> entries) {
        this.entries = entries.stream().filter(entry -> !entry.isClosed()).sorted(USE_FIRST).toList();
        this.entries.forEach(entry -> left.put(entry.getId(), entry.getContent().amount()));
    }

    private static Comparator<StockEntry> earliest(Function<EntryContent, @Nullable LocalDate> date) {
        return Comparator.comparing(entry -> date.apply(entry.getContent()),
                Comparator.nullsLast(Comparator.naturalOrder()));
    }

    /** What a line takes from an entry; 0 when it does not need it. */
    record Take(StockEntry entry, BigDecimal amount) {

        boolean isUsed() {
            return amount.signum() > 0;
        }
    }

    /** What is left of these entries together. */
    BigDecimal available(Predicate<StockEntry> from) {
        return entries.stream().filter(from).map(this::left).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** What is left of an entry that is in stock. */
    BigDecimal left(StockEntry entry) {
        return left.get(entry.getId());
    }

    /**
     * Takes {@code amount}, or as much of it as there is.
     *
     * @return all entries the line may take from, in the order of FM-S-4
     */
    List<Take> take(Predicate<StockEntry> from, BigDecimal amount) {
        List<Take> takes = new ArrayList<>();
        BigDecimal open = amount;
        for (StockEntry entry : entries.stream().filter(from).toList()) {
            BigDecimal taken = open.min(left(entry));
            open = open.subtract(taken);
            left.merge(entry.getId(), taken, BigDecimal::subtract);
            takes.add(new Take(entry, taken));
        }
        return takes;
    }
}
