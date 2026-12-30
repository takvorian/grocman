package de.tiktak.grocman.notification.domain;

import org.jspecify.annotations.Nullable;

/**
 * Where and as whom mails are sent.
 *
 * @param username {@code null}: without sign-in
 */
record MailAccount(String host, int port, SmtpSecurity security, @Nullable String username, String password,
        String senderAddress, String senderName) {

    /** Q-SEC-9: neither user name nor password. */
    @Override
    public String toString() {
        return "MailAccount[" + host + ":" + port + ", " + security + "]";
    }
}
