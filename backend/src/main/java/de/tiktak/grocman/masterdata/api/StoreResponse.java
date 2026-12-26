package de.tiktak.grocman.masterdata.api;

import org.jspecify.annotations.Nullable;

/**
 * A store (W10.1).
 *
 * @param logoFileId the logo, a PNG of at most 256 px edge length, read with {@code GET /api/v1/files/{id}} (FM-L-2);
 *     absent without logo: then the client shows the name on {@code color}
 * @param color {@code #RRGGBB} in upper case
 * @param receiptText text identifying the store on receipts (FM-L-4); absent when the name counts
 * @param sortOrder position in the list, ascending
 */
public record StoreResponse(Long id, Long version, String name, @Nullable String description,
        @Nullable Long logoFileId, String color, @Nullable String receiptText, Integer sortOrder, Boolean active,
        StoreUsageResponse usage) {
}
