package de.tiktak.grocman.notification.persistence;

import de.tiktak.grocman.notification.domain.NotificationMail;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationMailRepository extends JpaRepository<NotificationMail, Long> {

    @Query("select m.id from NotificationMail m where m.nextAttemptAt <= :now order by m.nextAttemptAt, m.id")
    List<Long> findDue(@Param("now") Instant now);

    /** Collected mails of earlier days that wait for another attempt. */
    @Query("select m from NotificationMail m where m.collectedOn < :day and m.nextAttemptAt is not null")
    List<NotificationMail> findWaitingOfDaysBefore(@Param("day") LocalDate day);

    /** Finished mails whose notifications are gone; while one is there, its mail tells that it has been mailed. */
    @Query("""
            select m.id from NotificationMail m where m.createdAt < :limit and m.nextAttemptAt is null
            and not exists (select l.id from MailedNotification l where l.mail = m) order by m.id""")
    List<Long> findIdsWithoutNotifications(@Param("limit") Instant limit, Limit most);

    @Query("select distinct m.userId from NotificationMail m where m.id in :ids")
    List<Long> findUsers(@Param("ids") Collection<Long> ids);

    @Modifying
    @Query("delete from NotificationMail m where m.id = :id")
    void removeById(@Param("id") long id);
}
