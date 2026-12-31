package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * Which picture a product has (FM-P-9).
 *
 * @param pictureFileId number of the stored file, {@code null} without a picture
 */
public record ProductPicture(long id, long version, String name, @Nullable Long pictureFileId) {
}
