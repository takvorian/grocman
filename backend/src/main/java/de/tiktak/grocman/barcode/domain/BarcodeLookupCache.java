package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * What a service said about a barcode (FM-BC-3): found or not found, never a failure (D34 (d)). A technical record,
 * replaced and deleted without a trace; {@link LookupCache} is the only user.
 */
@Entity
public class BarcodeLookupCache extends BaseEntity {

    static final int PRODUCT_MAX_LENGTH = 8000;
    private static final int BARCODE_MAX_LENGTH = 64;

    @Column(nullable = false, updatable = false)
    private Long providerId;

    @Column(nullable = false, updatable = false, length = BARCODE_MAX_LENGTH)
    private String barcode;

    @Column(nullable = false, updatable = false)
    private Instant fetchedAt;

    /** JSON of {@link ServiceProduct}; {@code null}: not found. */
    @Column(updatable = false, length = PRODUCT_MAX_LENGTH)
    private @Nullable String product;

    protected BarcodeLookupCache() {
        // JPA
    }

    BarcodeLookupCache(long providerId, String barcode, Instant fetchedAt, @Nullable String product) {
        this.providerId = providerId;
        this.barcode = barcode;
        this.fetchedAt = fetchedAt;
        this.product = product;
    }

    public Long getProviderId() {
        return providerId;
    }

    public String getBarcode() {
        return barcode;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }

    public @Nullable String getProduct() {
        return product;
    }
}
