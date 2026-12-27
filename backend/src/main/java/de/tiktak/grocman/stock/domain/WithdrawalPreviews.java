package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Shows the plan of a withdrawal; all amounts are described together (FM-U-8). */
@Component
class WithdrawalPreviews {

    private final RequestedAmounts requested;
    private final StockAmounts amounts;
    private final StockViews views;

    WithdrawalPreviews(RequestedAmounts requested, StockAmounts amounts, StockViews views) {
        this.requested = requested;
        this.amounts = amounts;
        this.views = views;
    }

    List<WithdrawalPreview.Line> lines(RequestedAmounts.Plan plan) {
        Iterator<StockEntryView> entries = views.entries(plan.lines().stream().flatMap(line -> line.takes().stream())
                .map(StockChoice.Take::entry).toList()).iterator();
        Iterator<Availability> availabilities = requested.availabilities(plan.lines(), plan.choice()).iterator();
        Iterator<StockAmount> described = amounts.describe(plan.lines().stream()
                .flatMap(line -> amountsOf(line, plan.choice())).toList()).iterator();
        List<WithdrawalPreview.Line> lines = new ArrayList<>();
        for (PlannedWithdrawal line : plan.lines()) {
            lines.add(line(line, availabilities.next(), described, entries));
        }
        return lines;
    }

    /** In the order in which {@link #take} uses them. */
    private static Stream<StockAmounts.Item> amountsOf(PlannedWithdrawal line, StockChoice choice) {
        return line.takes().stream().flatMap(take -> Stream.of(take.amount(), choice.left(take.entry()))
                .map(amount -> new StockAmounts.Item(line.asked().product(), take.entry().getProductBarcodeId(),
                        amount)));
    }

    private static WithdrawalPreview.Line line(PlannedWithdrawal line, Availability availability,
            Iterator<StockAmount> described, Iterator<StockEntryView> entries) {
        PlannedWithdrawal.Asked asked = line.asked();
        return new WithdrawalPreview.Line(RecordRef.of(asked.product()),
                asked.entry() == null ? null : asked.entry().getId(), StateView.of(asked.state()), asked.amount(),
                asked.unit() == null ? null : UnitSummary.of(asked.unit()), availability,
                line.takes().stream().map(take -> take(take, described, entries.next())).toList());
    }

    private static WithdrawalPreview.Take take(StockChoice.Take take, Iterator<StockAmount> described,
            StockEntryView entry) {
        StockAmount taken = described.next();
        StockAmount rest = described.next();
        return new WithdrawalPreview.Take(entry, take.isUsed() ? taken : null, take.isUsed()
                ? EntryPrice.value(take.entry().getContent().pricePerUnit(), take.amount()) : null, rest);
    }
}
