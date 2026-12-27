package de.tiktak.grocman.notification.persistence;

import de.tiktak.grocman.notification.domain.Notification;
import de.tiktak.grocman.notification.domain.NotificationFilter;
import de.tiktak.grocman.notification.domain.NotificationRead;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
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

    private static Subquery<Long> readBy(long userId, Root<Notification> notification, CriteriaQuery<?> query,
            CriteriaBuilder builder) {
        Subquery<Long> subquery = query.subquery(Long.class);
        Root<NotificationRead> read = subquery.from(NotificationRead.class);
        return subquery.select(read.get("id")).where(
                builder.equal(read.get("notificationId"), notification.get("id")),
                builder.equal(read.get("userId"), userId));
    }
}
