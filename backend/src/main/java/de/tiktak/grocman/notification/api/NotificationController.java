package de.tiktak.grocman.notification.api;

import de.tiktak.grocman.notification.domain.TestMailService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Notifications (FM-N); so far the test of the mail settings (W23.2). */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "notifications")
public class NotificationController {

    private final TestMailService testMails;

    public NotificationController(TestMailService testMails) {
        this.testMails = testMails;
    }

    @PostMapping("/test-mail")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "sendTestMail", summary = "Send a test mail to the signed-in user",
            description = "With the saved settings, in the user's language; answers when the mail server has answered, "
                    + "after at most 25 seconds. 422 with the kind of the failure: MAIL_NOT_CONFIGURED, "
                    + "MAIL_ADDRESS_MISSING (the user has none), MAIL_SERVER_UNREACHABLE, MAIL_ENCRYPTION_FAILED, "
                    + "MAIL_AUTHENTICATION_FAILED, MAIL_SENDER_REFUSED, MAIL_RECIPIENT_REFUSED, "
                    + "MAIL_TEMPORARILY_REFUSED, MAIL_TIMEOUT or MAIL_NOT_SENT.")
    public TestMailResponse sendTestMail() {
        return new TestMailResponse(testMails.sendToCurrentUser());
    }
}
