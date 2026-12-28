package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An event users are told about (FM-N-1): open as long as what it says is so, resolved afterwards. The same event later
 * is a notification of its own (FM-CH-3). It names product and stock entry without foreign key, so that writing it
 * locks nothing a booking needs; the product may therefore be gone, and then nobody is told about it any more.
 */
@Entity
public class Notification extends BaseEntity {

    static final int TYPE_LENGTH = 30;
    static final int OPEN_KEY_LENGTH = 60;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = TYPE_LENGTH)
    private NotificationType type;

    @Column(nullable = false, updatable = false)
    private long productId;

    @Column(updatable = false)
    private @Nullable Long stockEntryId;

    /** What it is about, as long as it is open; unique, so that nothing is ever reported twice at the same time. */
    @Column(length = OPEN_KEY_LENGTH)
    private @Nullable String openKey;

    private @Nullable Instant mailedAt;

    private @Nullable Instant resolvedAt;

    protected Notification() {
    }

    Notification(NotificationEvent event) {
        this.type = event.type();
        this.productId = event.productId();
        this.stockEntryId = event.stockEntryId();
        this.openKey = event.key();
    }

    public NotificationType getType() {
        return type;
    }

    public long getProductId() {
        return productId;
    }

    /** {@code null}: it is about the product as a whole. */
    public @Nullable Long getStockEntryId() {
        return stockEntryId;
    }

    @Nullable String getOpenKey() {
        return openKey;
    }

    public boolean isOpen() {
        return openKey != null;
    }

    /** When the first mail about it was accepted by the mail server (FM-N-2). */
    public @Nullable Instant getMailedAt() {
        return mailedAt;
    }

    public @Nullable Instant getResolvedAt() {
        return resolvedAt;
    }

    void resolve(Instant now) {
        openKey = null;
        resolvedAt = now;
    }

    void markMailed(Instant now) {
        if (mailedAt == null) {
            mailedAt = now;
        }
    }
}
