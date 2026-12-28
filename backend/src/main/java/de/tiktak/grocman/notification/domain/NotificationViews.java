package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.stock.domain.LowStock;
import de.tiktak.grocman.stock.domain.StockEntryView;
import de.tiktak.grocman.stock.domain.StockStatusService;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Reads what notifications are about, for all of them together. */
@Component
class NotificationViews {

    private final NotificationRepository notifications;
    private final StockStatusService stock;

    NotificationViews(NotificationRepository notifications, StockStatusService stock) {
        this.notifications = notifications;
        this.stock = stock;
    }

    /**
     * One view per notification, in their order. When the product or the entry is gone, an open one is left out, as the
     * next run resolves it; a resolved one is shown without what is gone.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<NotificationView> of(Collection<Notification> shown) {
        if (shown.isEmpty()) {
            return List.of();
        }
        Map<Long, NotifiedProduct> products = byId(notifications.findProducts(shown.stream()
                .map(Notification::getProductId).collect(Collectors.toSet()), LocationType.COOLING),
                NotifiedProduct::id);
        Map<Long, StockEntryView> entries = byId(stock.entries(shown.stream().map(Notification::getStockEntryId)
                .filter(Objects::nonNull).collect(Collectors.toSet())), StockEntryView::id);
        boolean anyLow = shown.stream().anyMatch(one -> one.getType() == NotificationType.BELOW_MIN);
        Map<Long, LowStock> low = byId(anyLow ? stock.belowMinimum() : List.of(), one -> one.product().id());
        return shown.stream().filter(one -> !one.isOpen() || products.containsKey(one.getProductId())
                        && (one.getStockEntryId() == null || entries.containsKey(one.getStockEntryId())))
                .map(one -> view(one, products.get(one.getProductId()), entries, low)).toList();
    }

    private static <T> Map<Long, T> byId(List<T> records, Function<T, Long> id) {
        return records.stream().collect(Collectors.toMap(id, Function.identity()));
    }

    private static NotificationView view(Notification one, @Nullable NotifiedProduct product,
            Map<Long, StockEntryView> entries, Map<Long, LowStock> low) {
        if (product == null) {
            return new NotificationView(one.getId(), one.getType(), one.getCreatedAt(), one.getResolvedAt(), null,
                    null, null, null, null);
        }
        boolean toChill = one.getType() == NotificationType.TO_CHILL && one.isOpen();
        return new NotificationView(one.getId(), one.getType(), one.getCreatedAt(), one.getResolvedAt(),
                product.ref(), product.dueType(),
                one.getStockEntryId() == null ? null : entries.get(one.getStockEntryId()),
                one.getType() == NotificationType.BELOW_MIN ? low.get(product.id()) : null,
                toChill ? product.chillLocation() : null);
    }
}
