package de.tiktak.grocman.label.api;

import org.jspecify.annotations.Nullable;

/**
 * A product as the print list shows it (W27.1).
 *
 * @param version version of the product, for changing its label text
 * @param labelText short text for the label; absent: the name is printed (FM-QR-3)
 */
public record PrintListProductResponse(Long id, Long version, String name, @Nullable String labelText,
        Boolean active) {
}
