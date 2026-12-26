package de.tiktak.grocman.notification.domain;

/** What became of a mail (FM-N-4); stable, for the caller to decide on. */
public enum MailStatus {
    /** The mail server has accepted it for the recipient. */
    SENT,
    /** No mail server or no sender address is set. */
    NOT_CONFIGURED,
    /** The user is inactive or does not exist any more. */
    USER_INACTIVE,
    /** The user has no e-mail address. */
    ADDRESS_MISSING,
    /** No connection to the mail server: unknown name, nothing listens there, no answer, broken off. */
    SERVER_UNREACHABLE,
    /** No encrypted connection: not offered, or the certificate is not trusted or belongs to another server. */
    ENCRYPTION_FAILED,
    /** User name or password refused, or required but not set. */
    AUTHENTICATION_FAILED,
    SENDER_REFUSED,
    /** The address of the recipient is refused, by the mail server or because no mail can be sent to it. */
    RECIPIENT_REFUSED,
    /** Not finished within the time limit; the mail may have been accepted nevertheless. */
    TIMEOUT,
    /** Anything else, such as a refused content. */
    NOT_SENT
}
