package de.tiktak.grocman.notification.domain;

/**
 * What keeps the mails about an event from a user (FM-N-2), in the order in which it is looked at: the later one stands
 * nearer to a mail. Stable codes; labels {@code common.enum.MailObstacle.…}.
 */
public enum MailObstacle {
    /** The user is inactive or does not exist any more. */
    USER_INACTIVE(true),
    /** Nobody has marked the user as a recipient of mails. */
    NOT_A_RECIPIENT(true),
    /** The user has no e-mail address. */
    ADDRESS_MISSING(true),
    /** The event is mailed to nobody: its channel {@code EMAIL} is switched off. */
    EVENT_NOT_MAILED(true),
    /** The user has unsubscribed from the event. */
    UNSUBSCRIBED(true),
    /** No mail server or no sender address is set. */
    NO_MAIL_SERVER(false),
    /** No mail can be sent to the address of the user. */
    ADDRESS_INVALID(false);

    private final boolean leavesOut;

    MailObstacle(boolean leavesOut) {
        this.leavesOut = leavesOut;
    }

    /** Whether the event is not meant for the user at all; else only the sending of a mail would fail. */
    boolean leavesOut() {
        return leavesOut;
    }
}
