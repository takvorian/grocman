package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.text.UniqueNames;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/** A freely maintainable bundle of permissions (Q-SEC-5); the shipped ones carry a {@link SystemRole} key. */
@Entity
public class Role extends BaseEntity {

    /** Longest role name (column {@code role.name}). */
    public static final int NAME_MAX_LENGTH = 100;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(nullable = false, unique = true, length = UniqueNames.KEY_MAX_LENGTH)
    private String normalizedName;

    @Enumerated(EnumType.STRING)
    @Column(unique = true, length = 30)
    private SystemRole systemKey;

    @ElementCollection
    @CollectionTable(name = "role_permission", joinColumns = @JoinColumn(name = "role_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "permission", nullable = false, length = 40)
    private Set<Permission> permissions = new HashSet<>();

    protected Role() {
    }

    /** A role named {@code name} (trimmed); unique ignoring case and accents ({@link UniqueNames}). */
    public Role(String name, Set<Permission> permissions) {
        this.name = UniqueNames.displayName(name);
        this.normalizedName = UniqueNames.comparisonKey(name);
        this.permissions.addAll(permissions);
    }

    /** A shipped role with its default permissions. */
    public static Role shipped(SystemRole key, String name) {
        Role role = new Role(name, key.defaultPermissions());
        role.systemKey = key;
        return role;
    }

    public String getName() {
        return name;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    /**
     * Replaces the granted permissions (role administration).
     *
     * @throws IllegalStateException for the administrator role, which always has every permission (Q-SEC-6)
     */
    public void setPermissions(Set<Permission> granted) {
        if (systemKey != null && !systemKey.isEditable()) {
            throw new IllegalStateException("The role " + systemKey + " cannot be changed");
        }
        permissions.clear();
        permissions.addAll(granted);
    }

    public Optional<SystemRole> getSystemKey() {
        return Optional.ofNullable(systemKey);
    }

    /** The permissions the role grants: all of them for the administrator role (Q-SEC-6), else the stored ones. */
    public Set<Permission> effectivePermissions() {
        if (systemKey == SystemRole.ADMINISTRATOR) {
            return EnumSet.allOf(Permission.class);
        }
        return permissions.isEmpty() ? EnumSet.noneOf(Permission.class) : EnumSet.copyOf(permissions);
    }
}
