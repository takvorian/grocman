package de.tiktak.grocman.notification.domain;

import org.jspecify.annotations.Nullable;

/**
 * What became of a mail to a user (FM-N-4).
 *
 * @param address the address of the user; {@code null} when there is none to send to
 */
public record MailResult(MailStatus status, @Nullable String address) {

    public boolean isSent() {
        return status == MailStatus.SENT;
    }

    /** Whether trying again later can help, without anybody changing anything ({@link MailStatus#isTemporary}). */
    public boolean isTemporary() {
        return status.isTemporary();
    }
}
