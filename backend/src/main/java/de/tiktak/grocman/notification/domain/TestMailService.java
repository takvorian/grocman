package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.CurrentUser;
import java.util.List;
import org.springframework.stereotype.Service;

/** W23.2 "Testmail senden": shows whether the saved settings work. */
@Service
public class TestMailService {

    private static final MailContent CONTENT = new MailContent(MailText.of("server.mail.test.subject"),
            List.of(List.of(MailText.of("server.mail.test.text")), List.of(MailText.of("server.mail.test.reason"))));

    private final MailService mails;
    private final CurrentUser currentUser;

    TestMailService(MailService mails, CurrentUser currentUser) {
        this.mails = mails;
        this.currentUser = currentUser;
    }

    /**
     * Sends the test mail to the signed-in user.
     *
     * @return the address it was sent to
     * @throws BusinessRuleException 422 with a code per kind of failure ({@code MAIL_…})
     */
    public String sendToCurrentUser() {
        MailResult result = mails.send(currentUser.require().id(), CONTENT);
        if (!result.isSent()) {
            throw new BusinessRuleException(errorCode(result.status()));
        }
        return result.address();
    }

    static String errorCode(MailStatus failure) {
        return switch (failure) {
            case SENT -> throw new IllegalArgumentException("Not a failure");
            case NOT_CONFIGURED -> ErrorCodes.MAIL_NOT_CONFIGURED;
            case USER_INACTIVE, ADDRESS_MISSING -> ErrorCodes.MAIL_ADDRESS_MISSING;
            case SERVER_UNREACHABLE -> ErrorCodes.MAIL_SERVER_UNREACHABLE;
            case ENCRYPTION_FAILED -> ErrorCodes.MAIL_ENCRYPTION_FAILED;
            case AUTHENTICATION_FAILED -> ErrorCodes.MAIL_AUTHENTICATION_FAILED;
            case SENDER_REFUSED -> ErrorCodes.MAIL_SENDER_REFUSED;
            case RECIPIENT_REFUSED -> ErrorCodes.MAIL_RECIPIENT_REFUSED;
            case TEMPORARILY_REFUSED -> ErrorCodes.MAIL_TEMPORARILY_REFUSED;
            case TIMEOUT -> ErrorCodes.MAIL_TIMEOUT;
            case NOT_SENT -> ErrorCodes.MAIL_NOT_SENT;
        };
    }
}
