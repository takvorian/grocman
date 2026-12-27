package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Shows planned corrections: every entry before and after, and the difference (FM-BK-16). */
@Component
class CorrectionPreviews {

    private final StockAmounts amounts;
    private final UnitConversionResolver resolver;

    CorrectionPreviews(StockAmounts amounts, UnitConversionResolver resolver) {
        this.amounts = amounts;
        this.resolver = resolver;
    }

    /** What is the same for a corrected and a found entry. */
    private record Planned(@Nullable StockEntry entry, Product product, @Nullable Long barcodeId,
            @Nullable EntryContent before, EntryContent after, @Nullable EnteredAmount entered) {

        static Planned of(EntryChange change) {
            return switch (change) {
                case EntryChange.Change(StockEntry entry, EntryContent after, EnteredAmount entered) ->
                        new Planned(entry, entry.getProduct(), entry.getProductBarcodeId(), entry.getContent(), after,
                                entered);
                case EntryChange.Create(NewStockEntry entry, EntryContent _, EnteredAmount entered) ->
                        new Planned(null, entry.product(), entry.productBarcodeId(), null, entry.content(), entered);
            };
        }

        /** In the stock unit. */
        BigDecimal difference() {
            return before == null ? after.amount() : after.amount().subtract(before.amount());
        }

        boolean isEntered() {
            return entered != null;
        }

        Stream<StockAmounts.Item> amounts() {
            return Stream.of(before, after).filter(Objects::nonNull)
                    .map(content -> new StockAmounts.Item(product, barcodeId, content.amount()));
        }
    }

    List<CorrectionPreview.Line> of(List<EntryChange> changes) {
        List<Planned> planned = changes.stream().map(Planned::of).toList();
        Iterator<StockAmount> described = amounts.describe(planned.stream().flatMap(Planned::amounts).toList())
                .iterator();
        Iterator<Resolution> differences = differences(planned.stream().filter(Planned::isEntered).toList());
        List<CorrectionPreview.Line> lines = new ArrayList<>();
        for (Planned next : planned) {
            CorrectionPreview.Content before = next.before() == null ? null : content(next.before(), described);
            lines.add(new CorrectionPreview.Line(next.entry() == null ? null : next.entry().getId(),
                    RecordRef.of(next.product()), before, content(next.after(), described), next.difference(),
                    UnitSummary.of(next.product().getStockUnit()),
                    next.isEntered() ? enteredDifference(differences.next()) : null,
                    next.isEntered() ? UnitSummary.of(next.entered().unit()) : null,
                    EntryPrice.value(next.after().pricePerUnit(), next.difference()),
                    next.before() == null && FreezerPassage.between(null, next.after().location())
                            .isUnsuitableFor(next.product()), warnings(next)));
        }
        return lines;
    }

    private Iterator<Resolution> differences(List<Planned> entered) {
        return entered.isEmpty() ? List.<Resolution>of().iterator()
                : resolver.tryResolveEach(entered.stream().map(next -> new ConversionQuery(next.difference(),
                        next.product().getStockUnit().getId(), next.entered().unit().getId())).toList(),
                        entered.stream().map(next -> ConversionContexts.withBarcode(next.product(), next.barcodeId()))
                                .toList()).iterator();
    }

    /** A difference too small for the unit is left out; the one in the stock unit is always there. */
    private static @Nullable BigDecimal enteredDifference(Resolution resolution) {
        return resolution instanceof Resolution.Resolved resolved ? resolved.result().result() : null;
    }

    private static CorrectionPreview.Content content(EntryContent content, Iterator<StockAmount> described) {
        return new CorrectionPreview.Content(described.next(), StateView.of(content.state()),
                RecordRef.of(content.location()), content.dueDate(), content.chillFrom(), content.purchasedOn(),
                EntryPrice.shown(content.pricePerUnit()),
                EntryPrice.value(content.pricePerUnit(), content.amount()), content.opened(),
                content.openedOn(), content.frozenOn(), StockViews.containerType(content.containerType()),
                content.tareWeight());
    }

    private static List<CorrectionWarning> warnings(Planned planned) {
        return planned.before() != null && planned.after().amount().signum() == 0
                ? List.of(CorrectionWarning.CLOSES_ENTRY) : List.of();
    }
}
