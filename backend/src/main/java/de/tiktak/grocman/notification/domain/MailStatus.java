package de.tiktak.grocman.notification.domain;

/** What became of a mail (FM-N-4); stable, for the caller to decide on. */
public enum MailStatus {
    /** The mail server has accepted it for the recipient. */
    SENT(false),
    /** No mail server or no sender address is set. */
    NOT_CONFIGURED(false),
    /** The user is inactive or does not exist any more. */
    USER_INACTIVE(false),
    /** The user has no e-mail address. */
    ADDRESS_MISSING(false),
    /**
     * No connection to the mail server: unknown name, nothing listens there, no answer, broken off. When it broke off
     * at the very end, the mail may have been accepted nevertheless.
     */
    SERVER_UNREACHABLE(true),
    /** No encrypted connection: not offered, or the certificate is not trusted or belongs to another server. */
    ENCRYPTION_FAILED(false),
    /** User name or password refused, or required but not set. */
    AUTHENTICATION_FAILED(false),
    SENDER_REFUSED(false),
    /** The address of the recipient is refused, by the mail server or because no mail can be sent to it. */
    RECIPIENT_REFUSED(false),
    /** Refused for now (reply 4xx), at whatever step: overloaded, shutting down, greylisting. */
    TEMPORARILY_REFUSED(true),
    /** Not finished within the time limit; the mail may have been accepted nevertheless. */
    TIMEOUT(true),
    /** Anything else, such as a refused content. */
    NOT_SENT(false);

    private final boolean temporary;

    MailStatus(boolean temporary) {
        this.temporary = temporary;
    }

    /** See {@link MailResult#isTemporary}: also a mistyped host, so whoever tries again must limit it. */
    public boolean isTemporary() {
        return temporary;
    }
}
