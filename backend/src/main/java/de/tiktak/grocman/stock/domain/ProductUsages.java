package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionSum;
import de.tiktak.grocman.masterdata.domain.ConvertedSum;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * How much of a product was consumed and how much spoiled in the last days (W04.2). What counts as which, and that a
 * reversed booking counts nowhere, is what the sums of the journal say ({@link JournalPart}). Bookings keep the stock
 * unit of their time (FM-U-6): they are converted with the package their entry was bought with, or stand apart, without
 * a conversion as well as when all of a unit together would be rounded to 0.
 */
@Component
class ProductUsages {

    /** Today and the 29 days before. */
    static final int DAYS = 30;

    private final JournalService journal;
    private final UnitConversionResolver resolver;
    private final InstallationCalendar calendar;

    ProductUsages(JournalService journal, UnitConversionResolver resolver, InstallationCalendar calendar) {
        this.journal = journal;
        this.resolver = resolver;
        this.calendar = calendar;
    }

    /** Runs in the transaction of its caller. */
    ProductUsage of(Product product) {
        LocalDate today = calendar.today();
        LocalDate from = today.minusDays(DAYS - 1L);
        List<JournalSum> sums = journal.sums(new JournalFilter(calendar.startOf(from),
                calendar.startOf(today.plusDays(1)), List.of(), null, product.getId(), null, null, null, null, null,
                null));
        List<JournalSum> consumed = of(JournalPart.CONSUMPTION, sums);
        List<JournalSum> spoiled = of(JournalPart.SPOILAGE, sums);
        Map<Long, UnitSummary> units = journal.units(sums);
        return new ProductUsage(from, today, UnitSummary.of(product.getStockUnit()), used(consumed, product, units),
                used(spoiled, product, units));
    }

    private static List<JournalSum> of(JournalPart part, List<JournalSum> sums) {
        return sums.stream().filter(sum -> sum.part() == part).toList();
    }

    private ProductUsage.Used used(List<JournalSum> sums, Product product, Map<Long, UnitSummary> units) {
        Set<JournalSum> apart = apart(sums, product);
        List<JournalSum> together = sums.stream().filter(sum -> !apart.contains(sum)).toList();
        boolean nothingConverts = !apart.isEmpty() && together.isEmpty();
        return new ProductUsage.Used(nothingConverts ? null
                : resolver.sumEach(List.of(inStockUnit(together, product))).getFirst().amount(),
                JournalTotals.byUnit(List.copyOf(apart), units));
    }

    /** What has no conversion into the stock unit, and the units of which all that converts is rounded to 0. */
    private Set<JournalSum> apart(List<JournalSum> sums, Product product) {
        List<List<JournalSum>> byUnit = List.copyOf(sums.stream()
                .filter(sum -> sum.unitId() != product.getStockUnit().getId())
                .collect(Collectors.groupingBy(JournalSum::unitId)).values());
        List<List<JournalSum>> asked = Stream.concat(byUnit.stream(),
                byUnit.stream().flatMap(List::stream).map(List::of)).toList();
        List<ConvertedSum> converted = resolver.sumEach(asked.stream().map(sum -> inStockUnit(sum, product)).toList());
        Set<JournalSum> apart = new HashSet<>();
        for (int index = 0; index < asked.size(); index++) {
            boolean isWholeUnit = index < byUnit.size();
            ConvertedSum sum = converted.get(index);
            if (isWholeUnit ? sum.amount().signum() == 0 : !sum.complete()) {
                apart.addAll(asked.get(index));
            }
        }
        return apart;
    }

    private static ConversionSum inStockUnit(List<JournalSum> sums, Product product) {
        return new ConversionSum(sums.stream().map(sum -> new ConversionSum.Part(sum.amount().abs(), sum.unitId(),
                ConversionContexts.withBarcode(product, sum.productBarcodeId()))).toList(),
                product.getStockUnit().getId());
    }
}
