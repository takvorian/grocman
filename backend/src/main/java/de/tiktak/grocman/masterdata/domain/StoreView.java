package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * A store as read after the transaction (W10.1).
 *
 * @param logoFileId the logo, a PNG of at most 256 px edge length (FM-L-2); none when {@code null}
 * @param color {@code #RRGGBB} in upper case
 * @param receiptText text identifying the store on receipts (FM-L-4); without it the name counts
 * @param uses products and other uses
 */
public record StoreView(long id, long version, String name, @Nullable String description, @Nullable Long logoFileId,
        String color, @Nullable String receiptText, int sortOrder, boolean active, UseCounts uses) {

    static StoreView of(Store store, UseCounts uses) {
        return new StoreView(store.getId(), store.getVersion(), store.getName(), store.getDescription(),
                store.getLogoFileId(), store.getColor(), store.getReceiptText(), store.getSortOrder(), store.isActive(),
                uses);
    }
}
