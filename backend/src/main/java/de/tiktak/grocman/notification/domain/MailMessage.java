package de.tiktak.grocman.notification.domain;

import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.net.IDN;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import java.util.regex.Pattern;

/** A plain-text mail in UTF-8 to one recipient (FM-N-4). */
final class MailMessage extends MimeMessage {

    private static final String CHARSET = StandardCharsets.UTF_8.name();
    private static final Pattern PRINTABLE_ASCII = Pattern.compile("[!-~]+");

    private final String messageId;

    private MailMessage(String domain) {
        super((Session) null);
        this.messageId = "<" + UUID.randomUUID() + "@" + domain + ">";
    }

    /** @throws MessagingException when one of the addresses is none */
    static MailMessage of(InternetAddress sender, InternetAddress recipient, String subject, String body,
            Instant sentAt) throws MessagingException {
        MailMessage message = new MailMessage(domain(sender.getAddress()));
        message.setFrom(sender);
        message.setRecipient(Message.RecipientType.TO, recipient);
        message.setSubject(subject, CHARSET);
        message.setSentDate(Date.from(sentAt));
        message.setHeader("Auto-Submitted", "auto-generated"); // RFC 3834: no absence notes in reply
        message.setText(body, CHARSET);
        message.saveChanges();
        return message;
    }

    /** Whether {@link #address} takes it: a setting is checked with the rules of sending. Asks no name server. */
    static boolean isAddress(String email) {
        try {
            address(email, "");
            return true;
        } catch (AddressException none) {
            return false;
        }
    }

    /**
     * An address with the name shown beside it. A domain with other characters than ASCII gets its ASCII form; such
     * characters before the {@code @} are refused, because the client would cut them down to other characters.
     *
     * @throws AddressException when no mail can be sent to it
     */
    static InternetAddress address(String email, String name) throws AddressException {
        int at = email.lastIndexOf('@');
        if (at < 1) {
            throw new AddressException("No @");
        }
        try {
            String ascii = email.substring(0, at + 1) + IDN.toASCII(email.substring(at + 1),
                    IDN.USE_STD3_ASCII_RULES);
            if (!PRINTABLE_ASCII.matcher(ascii).matches()) {
                throw new AddressException("Not in printable ASCII");
            }
            InternetAddress address = new InternetAddress(ascii, name, CHARSET);
            address.validate();
            return address;
        } catch (IllegalArgumentException | UnsupportedEncodingException invalid) {
            throw new AddressException("Not a domain");
        }
    }

    private static String domain(String address) {
        return address.substring(address.lastIndexOf('@') + 1);
    }

    /** The library's own id names this computer and is made from its clock. */
    @Override
    protected void updateMessageID() throws MessagingException {
        setHeader("Message-ID", messageId);
    }
}
