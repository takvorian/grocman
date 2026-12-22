package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * A store as entered (W10.1).
 *
 * @param color {@code #RRGGBB} ({@code common.validation.Colors}), any case
 * @param receiptText text in the header of a receipt that identifies the store (FM-L-4); blank means none
 */
public record StoreDraft(String name, @Nullable String description, String color, @Nullable String receiptText,
        boolean active) {
}
