package de.tiktak.grocman.notification.domain;

import org.jspecify.annotations.Nullable;

/**
 * What became of a mail to a user (FM-N-4).
 *
 * @param address the address of the user; {@code null} when there is none to send to
 * @param mayHaveArrived whether the mail server may have accepted the mail: always when it is sent, and when the
 *     connection broke off or the time was up after the whole mail had been handed over, but before the server
 *     answered. Sending such a mail again can deliver it twice. {@code false}: it has certainly not arrived
 */
public record MailResult(MailStatus status, @Nullable String address, boolean mayHaveArrived) {

    public boolean isSent() {
        return status == MailStatus.SENT;
    }

    /**
     * Whether trying again later can help, without anybody changing anything. This cannot be told from a mistyped host
     * or a pair of port and encryption that do not belong together, which also end as unreachable or in the time limit:
     * a caller must limit how often it tries again, and must look at {@link #mayHaveArrived} first.
     */
    public boolean isTemporary() {
        return status.isTemporary();
    }

    /** Whether every other mail would end the same way at the moment, after the same long wait. */
    boolean isServerDown() {
        return status == MailStatus.SERVER_UNREACHABLE || status == MailStatus.TIMEOUT;
    }

    /** Whether it failed because of this user; every other failure for good lies in the settings or at the server. */
    boolean concernsRecipient() {
        return status == MailStatus.USER_INACTIVE || status == MailStatus.ADDRESS_MISSING
                || status == MailStatus.RECIPIENT_REFUSED;
    }
}
