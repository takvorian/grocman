package de.tiktak.grocman.notification.persistence;

import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.notification.domain.Notification;
import de.tiktak.grocman.notification.domain.NotificationFilter;
import de.tiktak.grocman.notification.domain.NotificationRead;
import de.tiktak.grocman.stock.domain.StockEntry;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/** The list of notifications of one user (API-SYS). */
public final class NotificationSpecifications {

    private NotificationSpecifications() {
    }

    public static Specification<Notification> matching(NotificationFilter filter) {
        return (notification, query, builder) -> {
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(notification.get("type").in(filter.types()));
            conditions.add(builder.or(builder.isNull(notification.get("openKey")),
                    subjectExists(notification, query, builder)));
            conditions.add(filter.since() == null
                    ? builder.isNotNull(notification.get("openKey"))
                    : builder.or(builder.greaterThanOrEqualTo(notification.get("createdAt"), filter.since()),
                            builder.greaterThanOrEqualTo(notification.get("resolvedAt"), filter.since())));
            if (filter.unreadOnly()) {
                conditions.add(builder.not(builder.exists(readBy(filter.userId(), notification, query, builder))));
            }
            return builder.and(conditions.toArray(Predicate[]::new));
        };
    }

    private static Predicate subjectExists(Root<Notification> notification, CriteriaQuery<?> query,
            CriteriaBuilder builder) {
        Path<Long> entryId = notification.get("stockEntryId");
        return builder.and(builder.exists(named(Product.class, notification.get("productId"), query, builder)),
                builder.or(builder.isNull(entryId), builder.exists(named(StockEntry.class, entryId, query, builder))));
    }

    /** The record a notification names without foreign key, if it is still there. */
    private static Subquery<Long> named(Class<?> type, Path<Long> id, CriteriaQuery<?> query,
            CriteriaBuilder builder) {
        Subquery<Long> subquery = query.subquery(Long.class);
        Root<?> record = subquery.from(type);
        return subquery.select(record.get("id")).where(builder.equal(record.get("id"), id));
    }

    private static Subquery<Long> readBy(long userId, Root<Notification> notification, CriteriaQuery<?> query,
            CriteriaBuilder builder) {
        Subquery<Long> subquery = query.subquery(Long.class);
        Root<NotificationRead> read = subquery.from(NotificationRead.class);
        return subquery.select(read.get("id")).where(
                builder.equal(read.get("notificationId"), notification.get("id")),
                builder.equal(read.get("userId"), userId));
    }
}
