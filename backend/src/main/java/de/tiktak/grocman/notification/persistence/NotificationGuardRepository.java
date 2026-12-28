package de.tiktak.grocman.notification.persistence;

import de.tiktak.grocman.notification.domain.NotificationGuard;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface NotificationGuardRepository extends JpaRepository<NotificationGuard, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from NotificationGuard g")
    Optional<NotificationGuard> findLocked();

    /** The one row, locked until the end of the transaction; the change log creates it. */
    default NotificationGuard lock() {
        return findLocked().orElseThrow(NotificationGuardRepository::missing);
    }

    /** The one row as it is, without waiting for anybody. */
    default NotificationGuard read() {
        return findAll().stream().findFirst().orElseThrow(NotificationGuardRepository::missing);
    }

    private static IllegalStateException missing() {
        return new IllegalStateException("The table notification_guard is empty");
    }
}
