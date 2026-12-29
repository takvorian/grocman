package de.tiktak.grocman.notification.api;

import de.tiktak.grocman.notification.domain.NotificationRecipients;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** W23.5: what the profile says about mails; every user learns it about themselves only. */
@RestController
@RequestMapping("/api/v1/me/notification-mails")
@Tag(name = "notifications")
public class MyNotificationMailsController {

    private final NotificationRecipients recipients;
    private final CurrentUser currentUser;
    private final NotificationMapper mapper;

    public MyNotificationMailsController(NotificationRecipients recipients, CurrentUser currentUser,
            NotificationMapper mapper) {
        this.recipients = recipients;
        this.currentUser = currentUser;
        this.mapper = mapper;
    }

    @GetMapping
    @AuthenticatedEndpoint
    @Operation(operationId = "listMyNotificationMails", summary = "Which events are mailed to the signed-in user",
            description = "One entry per event, in the order of the events. Of several obstacles the first is named, "
                    + "in the order USER_INACTIVE, NOT_A_RECIPIENT, ADDRESS_MISSING, EVENT_NOT_MAILED (mailed to "
                    + "nobody), UNSUBSCRIBED, NO_MAIL_SERVER, ADDRESS_INVALID.")
    public List<MailReachResponse> list() {
        return recipients.mailReach(currentUser.require().id()).stream().map(mapper::toResponse).toList();
    }
}
