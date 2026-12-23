package de.tiktak.grocman.barcode.api;

import io.swagger.v3.oas.annotations.media.Schema;

/** The product after taking over a picture. */
public record LookupPictureResponse(@Schema(description = "New version of the product.") Long version,
        @Schema(description = "The copied picture (GET /files/{id}).") Long pictureFileId) {
}
