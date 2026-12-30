package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.stock.domain.LowStock;
import de.tiktak.grocman.stock.domain.StockEntryView;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A notification with what it is about, as that is now.
 *
 * @param id {@code null} for one about to be reported, as for the preview of the daily mail
 * @param createdAt {@code null} likewise
 * @param product {@code null}: it is resolved, and the product has been deleted
 * @param dueType what the due date of the product means; {@code null} without product
 * @param entry {@code null}: it is about the product as a whole, or it is resolved and the entry is gone
 * @param lowStock only for {@code BELOW_MIN}, and only while it is so
 * @param chillLocation only for {@code TO_CHILL} while it is open: where the quick action moves the entry (FM-CH-4);
 *     {@code null}: the user has to choose
 */
public record NotificationView(@Nullable Long id, NotificationType type, @Nullable Instant createdAt,
        @Nullable Instant resolvedAt,
        @Nullable RecordRef product, @Nullable DueType dueType, @Nullable StockEntryView entry,
        @Nullable LowStock lowStock, @Nullable RecordRef chillLocation) {
}
