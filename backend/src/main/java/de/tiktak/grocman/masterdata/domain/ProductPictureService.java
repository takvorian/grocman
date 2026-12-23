package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.file.domain.FileType;
import org.springframework.stereotype.Service;

/**
 * Gives a product its picture (FM-P-9), whatever the source: an upload or the picture of a barcode service. The picture
 * is checked and scaled ({@link PictureImages}) before the transaction starts, so no database connection is held while
 * decoding.
 */
@Service
public class ProductPictureService {

    private static final String FILE_NAME = "product-picture";

    private final PictureImages images;
    private final ProductService products;

    ProductPictureService(PictureImages images, ProductService products) {
        this.images = images;
        this.products = products;
    }

    /**
     * Makes {@code picture} the picture of the product and deletes the previous one.
     *
     * @throws de.tiktak.grocman.file.domain.FileTooLargeException 413 beyond 10 MiB
     * @throws de.tiktak.grocman.common.error.ValidationException 400 as {@link PictureImages#prepare}
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    public ProductView replace(long productId, long version, byte[] picture) {
        return products.attachPicture(productId, version, prepare(picture));
    }

    /**
     * Checks and scales a picture for {@link ProductService#attachPicture}, for callers that store it together with
     * other changes in one transaction. Call it outside any transaction.
     */
    public PreparedPicture prepare(byte[] picture) {
        byte[] content = images.prepare(PictureUse.PRODUCT, picture);
        boolean jpeg = FileType.detect(content).filter(FileType.JPEG::equals).isPresent();
        return new PreparedPicture(FILE_NAME + (jpeg ? ".jpg" : ".png"), content);
    }
}
