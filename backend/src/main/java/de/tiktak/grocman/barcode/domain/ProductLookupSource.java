package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.jspecify.annotations.Nullable;

/**
 * Where the data or the picture of a product was taken from, and under which licence (D34 (b)). Copied, not referenced:
 * it stays true when the service is renamed or deleted. The database deletes it with its product, and that of a picture
 * with the file, so a picture replaced or removed never keeps a wrong origin.
 */
@Entity
public class ProductLookupSource extends BaseEntity {

    private static final int PART_MAX_LENGTH = 20;
    private static final int BARCODE_MAX_LENGTH = 64;
    private static final int ADDRESS_MAX_LENGTH = 1000;
    private static final int LICENCE_NAME_MAX_LENGTH = 100;
    private static final int LICENCE_ADDRESS_MAX_LENGTH = 200;

    @Column(nullable = false, updatable = false)
    private Long productId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = PART_MAX_LENGTH)
    private LookupPart part;

    @Column(updatable = false)
    private @Nullable Long fileId;

    @Column(nullable = false, updatable = false, length = BARCODE_MAX_LENGTH)
    private String barcode;

    @Column(nullable = false, updatable = false, length = NamedRecord.NAME_MAX_LENGTH)
    private String serviceName;

    @Column(updatable = false, length = ADDRESS_MAX_LENGTH)
    private @Nullable String productAddress;

    @Column(updatable = false, length = LICENCE_NAME_MAX_LENGTH)
    private @Nullable String licenceName;

    @Column(updatable = false, length = LICENCE_ADDRESS_MAX_LENGTH)
    private @Nullable String licenceAddress;

    protected ProductLookupSource() {
        // JPA
    }

    /** The same origin for another product. */
    private ProductLookupSource(long productId, ProductLookupSource original) {
        this.productId = productId;
        this.part = original.part;
        this.barcode = original.barcode;
        this.serviceName = original.serviceName;
        this.productAddress = original.productAddress;
        this.licenceName = original.licenceName;
        this.licenceAddress = original.licenceAddress;
    }

    private ProductLookupSource(long productId, LookupPart part, @Nullable Long fileId, String barcode,
            SearchResult.Hit hit, @Nullable Licence licence) {
        this.productId = productId;
        this.part = part;
        this.fileId = fileId;
        this.barcode = barcode;
        this.serviceName = hit.source().name();
        this.productAddress = hit.product().productAddress();
        this.licenceName = licence == null ? null : licence.name();
        this.licenceAddress = licence == null ? null : licence.address();
    }

    static ProductLookupSource ofData(long productId, String barcode, SearchResult.Hit hit) {
        return new ProductLookupSource(productId, LookupPart.DATA, null, barcode, hit,
                hit.source().provider().dataLicence());
    }

    /** The origin of data copied from another product, which must be of {@link LookupPart#DATA}. */
    ProductLookupSource forCopy(long copyId) {
        return new ProductLookupSource(copyId, this);
    }

    static ProductLookupSource ofPicture(long productId, long fileId, String barcode, SearchResult.Hit hit) {
        return new ProductLookupSource(productId, LookupPart.PICTURE, fileId, barcode, hit,
                hit.source().provider().pictureLicence());
    }

    public Long getProductId() {
        return productId;
    }

    public LookupPart getPart() {
        return part;
    }

    public @Nullable Long getFileId() {
        return fileId;
    }

    public String getBarcode() {
        return barcode;
    }

    public String getServiceName() {
        return serviceName;
    }

    public @Nullable String getProductAddress() {
        return productAddress;
    }

    public @Nullable String getLicenceName() {
        return licenceName;
    }

    public @Nullable String getLicenceAddress() {
        return licenceAddress;
    }
}
