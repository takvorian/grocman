package de.tiktak.grocman.notification.api;

import de.tiktak.grocman.notification.domain.MailObstacle;
import de.tiktak.grocman.notification.domain.NotificationType;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Whether mails about an event reach the signed-in user (W23.5, FM-N-2). */
public record MailReachResponse(NotificationType type,
        @Schema(description = "Whether a mail about it would be sent to the signed-in user.") Boolean mailed,
        @Schema(description = "Why not. Absent: it would be sent.") @Nullable MailObstacle obstacle) {
}
