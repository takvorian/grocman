package de.tiktak.grocman.notification.persistence;

import de.tiktak.grocman.notification.domain.MailedNotification;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MailedNotificationRepository extends JpaRepository<MailedNotification, Long> {

    /** For every user, which of the open notifications are in a mail to them. */
    @Query("""
            select l from MailedNotification l join fetch l.mail
            where l.notificationId in (select n.id from Notification n where n.openKey is not null)""")
    List<MailedNotification> findOfOpenNotifications();

    @Query("select distinct l.userId from MailedNotification l where l.notificationId in :ids")
    List<Long> findUsers(@Param("ids") Collection<Long> ids);

    @Modifying
    @Query("delete from MailedNotification l where l.mail.id = :mailId and l.notificationId in :ids")
    void removeFromMail(@Param("mailId") long mailId, @Param("ids") Collection<Long> notificationIds);
}
