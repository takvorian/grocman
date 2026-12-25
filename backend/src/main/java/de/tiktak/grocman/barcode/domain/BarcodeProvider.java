package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.text.UniqueNames;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.OrderColumn;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.BatchSize;
import org.jspecify.annotations.Nullable;

/**
 * The settings of a service of the barcode lookup (FM-BC-1, W23.3): of a shipped one, found by its {@code service}
 * identifier, or a freely configured one (FM-BC-6), which also has an address, headers and paths.
 */
@Entity
public class BarcodeProvider extends BaseEntity {

    public static final int NAME_MAX_LENGTH = 100;
    public static final int CONTACT_MAX_LENGTH = 200;
    /**
     * Longest key or header value, enough for a signed token (JWT); encrypted and in Base64 it fits
     * {@value #ENCRYPTED_MAX_LENGTH} characters.
     */
    public static final int SECRET_MAX_LENGTH = 4096;
    static final int ENCRYPTED_MAX_LENGTH = 5600;
    /** FM-BC-3. */
    static final int DEFAULT_TIMEOUT_SECONDS = 3;
    public static final int MIN_TIMEOUT_SECONDS = 1;
    public static final int MAX_TIMEOUT_SECONDS = 10;
    public static final int ADDRESS_MAX_LENGTH = ServiceAddress.MAX_LENGTH;
    public static final int PATH_MAX_LENGTH = JsonPath.MAX_LENGTH;
    public static final int MOST_HEADERS = 10;
    public static final int MOST_PATHS = 20;
    static final int SERVICE_MAX_LENGTH = 50;
    private static final int FIELD_MAX_LENGTH = 30;
    private static final int BATCH_SIZE = 50;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(nullable = false, length = UniqueNames.KEY_MAX_LENGTH)
    private String normalizedName;

    @Column(updatable = false, length = SERVICE_MAX_LENGTH)
    private @Nullable String service;

    @Column(nullable = false)
    private boolean active;

    @Column(nullable = false)
    private int sortOrder;

    @Column(nullable = false)
    private int timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;

    @Column(length = CONTACT_MAX_LENGTH)
    private @Nullable String contact;

    @Column(length = ADDRESS_MAX_LENGTH)
    private @Nullable String address;

    @Column(length = ENCRYPTED_MAX_LENGTH)
    private @Nullable String encryptedKey;

    @ElementCollection
    @CollectionTable(name = "barcode_provider_header", joinColumns = @JoinColumn(name = "provider_id"))
    @OrderColumn(name = "sort_order")
    @BatchSize(size = BATCH_SIZE)
    private List<StoredHeader> headers = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "barcode_provider_path", joinColumns = @JoinColumn(name = "provider_id"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "field", length = FIELD_MAX_LENGTH)
    @Column(name = "json_path", nullable = false, length = PATH_MAX_LENGTH)
    @BatchSize(size = BATCH_SIZE)
    private Map<LookupField, String> paths = new EnumMap<>(LookupField.class);

    protected BarcodeProvider() {
        // JPA
    }

    private BarcodeProvider(String name, @Nullable String service, int sortOrder) {
        rename(name);
        this.service = service;
        this.active = true;
        this.sortOrder = sortOrder;
    }

    static BarcodeProvider shipped(String identifier, String name, int sortOrder) {
        return new BarcodeProvider(name, identifier, sortOrder);
    }

    static BarcodeProvider configured(String name, int sortOrder) {
        return new BarcodeProvider(name, null, sortOrder);
    }

    void rename(String newName) {
        name = UniqueNames.displayName(newName);
        normalizedName = UniqueNames.comparisonKey(newName);
    }

    /** What every service has. */
    void change(boolean newActive, int newTimeoutSeconds, @Nullable String newContact) {
        active = newActive;
        timeoutSeconds = newTimeoutSeconds;
        contact = newContact;
    }

    /** What only a configured service has. */
    void configure(String newAddress, List<StoredHeader> newHeaders, Map<LookupField, String> newPaths) {
        address = newAddress;
        if (!headers.equals(newHeaders)) {
            headers.clear();
            headers.addAll(newHeaders);
        }
        if (!paths.equals(newPaths)) {
            paths.clear();
            paths.putAll(newPaths);
        }
    }

    void setEncryptedKey(@Nullable String encryptedKey) {
        this.encryptedKey = encryptedKey;
    }

    void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    public String getName() {
        return name;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    /** Identifier of the shipped service, {@code null} for a configured one. */
    public @Nullable String getService() {
        return service;
    }

    public boolean isShipped() {
        return service != null;
    }

    public boolean isActive() {
        return active;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public @Nullable String getContact() {
        return contact;
    }

    public @Nullable String getAddress() {
        return address;
    }

    public @Nullable String getEncryptedKey() {
        return encryptedKey;
    }

    public List<StoredHeader> getHeaders() {
        return List.copyOf(headers);
    }

    public Map<LookupField, String> getPaths() {
        return Map.copyOf(paths);
    }
}
