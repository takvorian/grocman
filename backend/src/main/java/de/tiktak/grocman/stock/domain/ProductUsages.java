package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionSum;
import de.tiktak.grocman.masterdata.domain.ConvertedSum;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.setting.domain.SettingsService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * How much of a product was consumed and how much spoiled in the last days (W04.2). What counts as which, and that a
 * reversed booking counts nowhere, is what the sums of the journal say ({@link JournalPart}). Bookings keep the stock
 * unit of their time (FM-U-6): they are converted with the package their entry was bought with, or stand apart.
 */
@Component
class ProductUsages {

    /** Today and the 29 days before. */
    static final int DAYS = 30;

    private final JournalService journal;
    private final UnitConversionResolver resolver;
    private final InstallationCalendar calendar;
    private final SettingsService settings;

    ProductUsages(JournalService journal, UnitConversionResolver resolver, InstallationCalendar calendar,
            SettingsService settings) {
        this.journal = journal;
        this.resolver = resolver;
        this.calendar = calendar;
        this.settings = settings;
    }

    /** Runs in the transaction of its caller. */
    ProductUsage of(Product product) {
        LocalDate today = calendar.today();
        LocalDate from = today.minusDays(DAYS - 1L);
        List<JournalSum> sums = journal.sums(new JournalFilter(startOf(from), startOf(today.plusDays(1)), List.of(),
                null, product.getId(), null, null, null, null, null, null));
        List<JournalSum> consumed = of(JournalPart.CONSUMPTION, sums);
        List<JournalSum> spoiled = of(JournalPart.SPOILAGE, sums);
        Map<Long, UnitSummary> units = journal.units(sums);
        return new ProductUsage(from, today, UnitSummary.of(product.getStockUnit()), used(consumed, product, units),
                used(spoiled, product, units));
    }

    private Instant startOf(LocalDate day) {
        return day.atStartOfDay(settings.timeZone()).toInstant();
    }

    private static List<JournalSum> of(JournalPart part, List<JournalSum> sums) {
        return sums.stream().filter(sum -> sum.part() == part).toList();
    }

    /** The first sum has everything that converts; one more for each part says whether it does. */
    private ProductUsage.Used used(List<JournalSum> sums, Product product, Map<Long, UnitSummary> units) {
        long stockUnitId = product.getStockUnit().getId();
        List<ConversionSum.Part> parts = sums.stream().map(sum -> new ConversionSum.Part(sum.amount().abs(),
                sum.unitId(), ConversionContexts.withBarcode(product, sum.productBarcodeId()))).toList();
        List<ConversionSum> asked = new ArrayList<>(List.of(new ConversionSum(parts, stockUnitId)));
        parts.forEach(part -> asked.add(new ConversionSum(List.of(part), stockUnitId)));
        List<ConvertedSum> converted = resolver.sumEach(asked);
        List<JournalSum> apart = new ArrayList<>();
        for (int index = 0; index < sums.size(); index++) {
            if (!converted.get(index + 1).complete()) {
                apart.add(sums.get(index));
            }
        }
        boolean nothingConverts = !apart.isEmpty() && apart.size() == sums.size();
        return new ProductUsage.Used(nothingConverts ? null : converted.getFirst().amount(),
                JournalTotals.byUnit(apart, units));
    }
}
