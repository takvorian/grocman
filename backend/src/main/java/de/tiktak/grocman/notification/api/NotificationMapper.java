package de.tiktak.grocman.notification.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.notification.api.NotificationResponse.NotifiedMinimumStock;
import de.tiktak.grocman.notification.api.NotificationResponse.NotifiedStockEntry;
import de.tiktak.grocman.notification.domain.NotificationService.Shown;
import de.tiktak.grocman.notification.domain.NotificationView;
import de.tiktak.grocman.stock.domain.LowStock;
import de.tiktak.grocman.stock.domain.StockEntryView;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Notifications as the API shows them. */
@Component
public class NotificationMapper {

    NotificationResponse toResponse(Shown shown) {
        NotificationView view = shown.notification();
        return new NotificationResponse(view.id(), view.type(), view.createdAt(), view.resolvedAt(), shown.read(),
                toOptionalRef(view.product()), toEntry(view.entry(), view.dueType()), toMinimumStock(view.lowStock()),
                toOptionalRef(view.chillLocation()));
    }

    private static @Nullable NotifiedStockEntry toEntry(@Nullable StockEntryView entry,
            @Nullable DueType dueType) {
        return entry == null ? null : new NotifiedStockEntry(entry.id(), entry.version(), entry.amount().amount(),
                toRef(entry.amount().unit()), toRef(entry.location()), entry.dueDate(), dueType,
                entry.chillFrom(), entry.closedAt());
    }

    private static @Nullable NotifiedMinimumStock toMinimumStock(@Nullable LowStock low) {
        return low == null ? null : new NotifiedMinimumStock(low.minimum().amount(), low.minimum().available(),
                low.minimum().missing(), toRef(low.unit()), low.minimum().incomplete());
    }

    private static @Nullable Ref toOptionalRef(@Nullable RecordRef ref) {
        return ref == null ? null : toRef(ref);
    }

    private static Ref toRef(RecordRef ref) {
        return new Ref(ref.id(), ref.name());
    }

    private static UnitRef toRef(UnitSummary unit) {
        return new UnitRef(unit.id(), unit.name(), unit.namePlural(), unit.abbreviation(), unit.decimals(),
                unit.kind());
    }
}
