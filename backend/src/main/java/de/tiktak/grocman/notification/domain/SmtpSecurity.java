package de.tiktak.grocman.notification.domain;

/** How the connection to the mail server is protected; labels {@code common.enum.SmtpSecurity.…}. */
public enum SmtpSecurity {
    /** Not at all: password and mails are readable on the way. */
    NONE,
    /** Starts in plain text and must change to TLS before anything else is sent (usually port 587). */
    STARTTLS,
    /** TLS from the first byte (usually port 465). */
    TLS
}
