package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.text.UniqueNames;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import org.hibernate.annotations.SortNatural;

/**
 * A key type (FM-K-1): name, usage, "system" (shipped and not deletable, FM-K-2), "required" (FM-BK-4) and the
 * booking types it applies to. The assignment is a value collection (table {@code key_type_booking_type}, unique
 * per booking type, so a booking type has at most one key type on every database); changing it increments the
 * version of the key type like any other change.
 */
@Entity
public class KeyType extends BaseEntity {

    /** Longest key type name (column {@code key_type.name}). */
    public static final int NAME_MAX_LENGTH = 100;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(nullable = false, unique = true, length = UniqueNames.KEY_MAX_LENGTH)
    private String normalizedName;

    /** Column {@code key_usage}: {@code usage} is a reserved word in MariaDB. */
    @Enumerated(EnumType.STRING)
    @Column(name = "key_usage", nullable = false, length = 20, updatable = false)
    private KeyUsage usage;

    /** Column {@code is_system}: {@code system} is a reserved word in MariaDB and MySQL. */
    @Column(name = "is_system", nullable = false, updatable = false)
    private boolean system;

    @Column(nullable = false)
    private boolean required;

    @Enumerated(EnumType.STRING)
    @Column(unique = true, length = 30, updatable = false)
    private ShippedKeyType shippedKey;

    @ElementCollection
    @CollectionTable(name = "key_type_booking_type", joinColumns = @JoinColumn(name = "key_type_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "booking_type", nullable = false, unique = true, length = 20)
    @SortNatural // H9: assignments are written in enum order, the same in every request
    private SortedSet<BookingType> bookingTypes = new TreeSet<>();

    protected KeyType() {
    }

    /** A key type created by a user: never a system type. */
    public KeyType(String name, KeyUsage usage) {
        storeName(name);
        this.usage = usage;
    }

    /** A shipped key type named in the installation language (FM-K-2, FM-K-4, Q-I18N-7). */
    public static KeyType shipped(ShippedKeyType key, String name) {
        KeyType type = new KeyType(name, key.usage());
        type.system = key.system();
        type.shippedKey = key;
        type.required = key.required();
        type.bookingTypes.addAll(key.bookingTypes());
        return type;
    }

    /** Sets the name (trimmed); unique ignoring case and accents ({@link UniqueNames}). */
    public void rename(String newName) {
        storeName(newName);
    }

    private void storeName(String newName) {
        this.name = UniqueNames.displayName(newName);
        this.normalizedName = UniqueNames.comparisonKey(newName);
    }

    public String getName() {
        return name;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public KeyUsage getUsage() {
        return usage;
    }

    /** Shipped and not deletable (FM-K-2). */
    public boolean isSystem() {
        return system;
    }

    /** Bookings of the assigned booking types must carry a key of this type (FM-BK-4). */
    public boolean isRequired() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    /** Which shipped key type this was created from, if any. */
    public Optional<ShippedKeyType> getShippedKey() {
        return Optional.ofNullable(shippedKey);
    }

    /** The assigned booking types in their declaration order. */
    public Set<BookingType> getBookingTypes() {
        return bookingTypes.isEmpty() ? EnumSet.noneOf(BookingType.class) : EnumSet.copyOf(bookingTypes);
    }

    /** Replaces the assigned booking types, changing only the differences. */
    public void assignBookingTypes(Set<BookingType> assigned) {
        bookingTypes.retainAll(assigned);
        bookingTypes.addAll(assigned);
    }
}
