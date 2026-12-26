package de.tiktak.grocman.notification.domain;

/**
 * The events users are told about (FM-N, table {@code notification}); labels
 * {@code common.enum.NotificationType.…}.
 */
public enum NotificationType {
    /** Stock should go to a cooled location now (FM-CH). */
    TO_CHILL,
    /** Stock will soon reach its due date. */
    EXPIRING,
    /** Stock is past its due date. */
    EXPIRED,
    /** The stock of a product is below its minimum. */
    BELOW_MIN,
    /** Imported recipes have ingredients that belong to no product yet. */
    UNMAPPED_INGREDIENTS
}
