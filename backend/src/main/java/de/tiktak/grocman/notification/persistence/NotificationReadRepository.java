package de.tiktak.grocman.notification.persistence;

import de.tiktak.grocman.notification.domain.NotificationRead;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationReadRepository extends JpaRepository<NotificationRead, Long> {

    boolean existsByNotificationIdAndUserId(long notificationId, long userId);

    @Query("select r.notificationId from NotificationRead r where r.userId = :userId and r.notificationId in :ids")
    Set<Long> findReadIds(@Param("userId") long userId, @Param("ids") Collection<Long> ids);

    @Query("select distinct r.userId from NotificationRead r where r.notificationId in :ids")
    List<Long> findReaders(@Param("ids") Collection<Long> ids);
}
