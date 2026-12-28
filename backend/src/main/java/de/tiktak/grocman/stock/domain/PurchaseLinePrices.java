package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.BoughtAmount;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.ObservedPrice;
import de.tiktak.grocman.masterdata.domain.PriceProposal;
import de.tiktak.grocman.masterdata.domain.PriceProposals;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The prices of the lines of a purchase and the price history: what goes there (FM-PR-2) and what is proposed from it
 * (FM-PR-5). A dish that is bought keeps the price at its stock entry, but has no price history (FM-PR-8).
 */
@Component
class PurchaseLinePrices {

    private final PriceProposals proposals;
    private final InstallationCalendar calendar;

    PurchaseLinePrices(PriceProposals proposals, InstallationCalendar calendar) {
        this.proposals = proposals;
        this.calendar = calendar;
    }

    /**
     * The prices that were paid, as the price history wants them; a line without a purchase date was bought on the day
     * of the booking.
     *
     * @param lines as they were booked
     */
    List<ObservedPrice> paid(List<PlannedPurchaseLine> lines, Instant occurredAt) {
        return lines.stream().filter(line -> line.price() != null && line.product().getKind() != ProductKind.DISH)
                .map(line -> new ObservedPrice(line.product(),
                        line.purchasedOn() == null ? calendar.dayOf(occurredAt) : line.purchasedOn(), line.store(),
                        line.price(), line.amount(), line.unit(), line.barcode())).toList();
    }

    /** One per line; {@code null} where the line has a price or there is none to propose. */
    List<@Nullable PriceProposal> propose(List<PlannedPurchaseLine> lines) {
        Iterator<Optional<PriceProposal>> proposed = proposals.propose(lines.stream()
                .filter(PurchaseLinePrices::lacksPrice).map(line -> new BoughtAmount(line.product(), line.store(),
                        line.amount(), line.unit(), line.barcode())).toList()).iterator();
        List<@Nullable PriceProposal> found = new ArrayList<>();
        lines.forEach(line -> found.add(lacksPrice(line) ? proposed.next().orElse(null) : null));
        return found;
    }

    private static boolean lacksPrice(PlannedPurchaseLine line) {
        return line.price() == null && line.isConvertible();
    }
}
