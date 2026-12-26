package de.tiktak.grocman.masterdata.domain;

import org.springframework.stereotype.Service;

/**
 * Replaces the logo of a store (FM-L-2): the picture is checked and scaled ({@link PictureImages}) before the
 * transaction starts, so no database connection is held while decoding.
 */
@Service
public class StoreLogoService {

    private final PictureImages images;
    private final StoreService stores;

    StoreLogoService(PictureImages images, StoreService stores) {
        this.images = images;
        this.stores = stores;
    }

    /**
     * Makes {@code upload} the logo of the store and deletes the previous one.
     *
     * @throws de.tiktak.grocman.file.domain.FileTooLargeException 413 beyond 10 MiB
     * @throws de.tiktak.grocman.common.error.ValidationException 400 as {@link PictureImages#prepare}
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the store does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    public StoreView replace(long storeId, long version, byte[] upload) {
        return stores.attachLogo(storeId, version, images.prepare(PictureUse.LOGO, upload));
    }
}
