package de.tiktak.grocman.notification.persistence;

import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.notification.domain.Notification;
import de.tiktak.grocman.notification.domain.NotificationType;
import de.tiktak.grocman.notification.domain.NotifiedProduct;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository
        extends JpaRepository<Notification, Long>, JpaSpecificationExecutor<Notification> {

    @Query("select n from Notification n where n.openKey is not null order by n.id")
    List<Notification> findOpen();

    @Query("select n from Notification n where n.openKey is not null and n.type = :type order by n.id")
    List<Notification> findOpenOfType(@Param("type") NotificationType type);

    @Query("select n from Notification n where n.openKey is not null and n.productId in :productIds order by n.id")
    List<Notification> findOpenOfProducts(@Param("productIds") Collection<Long> productIds);

    /** Those of the ids that name a notification, in ascending order. */
    @Query("select n.id from Notification n where n.id in :ids order by n.id")
    List<Long> findExistingIds(@Param("ids") Collection<Long> ids);

    /** What the mail is about and still is so. */
    @Query("""
            select n from Notification n where n.openKey is not null
            and n.id in (select l.notificationId from MailedNotification l where l.mail.id = :mailId) order by n.id""")
    List<Notification> findOpenOfMail(@Param("mailId") long mailId);

    /** The products, and the location to chill their stock at: the consume location if it fits (FM-CH-4). */
    @Query("""
            select new de.tiktak.grocman.notification.domain.NotifiedProduct(p.id, p.name, p.shelfLife.dueType,
                l.id, l.name)
            from Product p left join p.consumeLocation l on l.active = true and l.type = :cooling
            where p.id in :ids""")
    List<NotifiedProduct> findProducts(@Param("ids") Collection<Long> ids, @Param("cooling") LocationType cooling);

    @Query("select n.id from Notification n where n.resolvedAt < :limit order by n.resolvedAt, n.id")
    List<Long> findIdsResolvedBefore(@Param("limit") Instant limit, Limit most);

    @Modifying
    @Query("delete from Notification n where n.id = :id")
    void removeById(@Param("id") long id);
}
