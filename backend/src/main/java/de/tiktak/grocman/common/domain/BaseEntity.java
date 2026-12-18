package de.tiktak.grocman.common.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import java.time.Instant;
import org.hibernate.proxy.HibernateProxy;

/**
 * Base class of every entity (FM conventions, Q-SEC-10, Q-NF-2).
 *
 * <ul>
 *   <li>{@code id}: from the sequence {@code <entity name in snake_case>_seq}, increment 50. The table name must
 *       therefore equal the snake_case entity name ({@code StockEntry} → {@code stock_entry},
 *       {@code stock_entry_seq}); {@code ddl-auto=validate} fails at start-up otherwise.</li>
 *   <li>{@code version}: optimistic lock; see {@link OptimisticLocking} for the client-side check.</li>
 *   <li>Audit columns: filled by {@link AuditListener} from the {@code Clock} bean and {@link CurrentUserProvider};
 *       {@code created_by}/{@code updated_by} are user ids, {@code null} means "system".</li>
 * </ul>
 */
@MappedSuperclass
@EntityListeners(AuditListener.class)
public abstract class BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    private Long id;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(updatable = false)
    private Long createdBy;

    @Column(nullable = false)
    private Instant updatedAt;

    private Long updatedBy;

    void markCreated(Instant now, Long userId) {
        createdAt = now;
        createdBy = userId;
        markUpdated(now, userId);
    }

    void markUpdated(Instant now, Long userId) {
        updatedAt = now;
        updatedBy = userId;
    }

    public Long getId() {
        return id;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Long getUpdatedBy() {
        return updatedBy;
    }

    /** Entities are equal when they have the same persistent class and the same (non-null) id. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof BaseEntity that) || persistentClass(this) != persistentClass(that)) {
            return false;
        }
        return id != null && id.equals(that.getId());
    }

    /** Constant per class so that the hash does not change when the id is assigned on persist. */
    @Override
    public int hashCode() {
        return persistentClass(this).hashCode();
    }

    private static Class<?> persistentClass(Object entity) {
        return entity instanceof HibernateProxy proxy
                ? proxy.getHibernateLazyInitializer().getPersistentClass()
                : entity.getClass();
    }
}
