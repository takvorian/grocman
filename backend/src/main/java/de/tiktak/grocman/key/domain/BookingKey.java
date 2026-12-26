package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.common.validation.Colors;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.util.Optional;

/**
 * A key (FM-K-1): name (unique within its key type, ignoring case and accents), colour, position, default and
 * active flag. Shown everywhere as a coloured badge. At most one key per key type is the default (FM-K-3); a key in
 * use is only deactivated, never deleted (FM-K-3). Both rules are kept by {@link BookingKeyService}.
 */
@Entity
public class BookingKey extends BaseEntity {

    /** Longest key name (column {@code booking_key.name}). */
    public static final int NAME_MAX_LENGTH = 100;
    /** A colour ({@link Colors#PATTERN}): {@code #} and six hexadecimal digits. Stored in upper case. */
    public static final String COLOR_PATTERN = Colors.PATTERN;
    /** Length of a stored colour. */
    public static final int COLOR_LENGTH = Colors.LENGTH;
    /** Longest code of a shipped key (column {@code booking_key.shipped_key}). */
    public static final int SHIPPED_KEY_LENGTH = 30;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "key_type_id", nullable = false, updatable = false)
    private KeyType keyType;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(nullable = false, length = UniqueNames.KEY_MAX_LENGTH)
    private String normalizedName;

    @Column(nullable = false, length = COLOR_LENGTH)
    private String color;

    @Column(nullable = false)
    private int sortOrder;

    /** Column {@code is_default}: {@code default} is a reserved word everywhere. */
    @Column(name = "is_default", nullable = false)
    private boolean defaultKey;

    @Column(nullable = false)
    private boolean active;

    /** Stable code of a shipped key ({@link ShippedKey#code()}), unique within the key type. */
    @Column(length = SHIPPED_KEY_LENGTH, updatable = false)
    private String shippedKey;

    protected BookingKey() {
    }

    /** An active key that is not the default, at position {@code sortOrder}. */
    public BookingKey(KeyType keyType, String name, String color, int sortOrder) {
        this.keyType = keyType;
        this.sortOrder = sortOrder;
        this.active = true;
        storeName(name);
        this.color = Colors.normalize(color);
    }

    /** Sets the name (trimmed); unique within the key type ignoring case and accents ({@link UniqueNames}). */
    public void rename(String newName) {
        storeName(newName);
    }

    private void storeName(String newName) {
        this.name = UniqueNames.displayName(newName);
        this.normalizedName = UniqueNames.comparisonKey(newName);
    }

    /** Sets the colour, a valid {@link #COLOR_PATTERN}, normalised to upper case. */
    public void recolor(String newColor) {
        this.color = Colors.normalize(newColor);
    }

    /** A shipped key (FM-K-2, FM-K-4) with its stable code, named in the installation language (Q-I18N-7). */
    public static BookingKey shipped(KeyType keyType, ShippedKey shipped, String name, int sortOrder) {
        BookingKey key = new BookingKey(keyType, name, shipped.color(), sortOrder);
        key.shippedKey = shipped.code();
        return key;
    }

    public KeyType getKeyType() {
        return keyType;
    }

    public String getName() {
        return name;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public String getColor() {
        return color;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    public boolean isDefaultKey() {
        return defaultKey;
    }

    public void setDefaultKey(boolean defaultKey) {
        this.defaultKey = defaultKey;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    /** The code of the shipped key this was created as, if any; it survives renames (FM-P-6). */
    public Optional<String> getShippedKey() {
        return Optional.ofNullable(shippedKey);
    }
}
