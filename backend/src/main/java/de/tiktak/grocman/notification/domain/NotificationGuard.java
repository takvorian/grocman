package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Entity;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * The one row that whoever writes notifications or plans mails locks first: what they decide by is then what all others
 * before them have written (FM-N-1).
 */
@Entity
public class NotificationGuard extends BaseEntity {

    private @Nullable LocalDate collectedOn;

    protected NotificationGuard() {
    }

    /** The last day of the household whose collected mails have been planned (FM-N-2). */
    @Nullable LocalDate getCollectedOn() {
        return collectedOn;
    }

    void setCollectedOn(@Nullable LocalDate day) {
        collectedOn = day;
    }
}
