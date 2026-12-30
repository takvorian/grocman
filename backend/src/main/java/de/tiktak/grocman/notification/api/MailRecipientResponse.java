package de.tiktak.grocman.notification.api;

import io.swagger.v3.oas.annotations.media.Schema;

/** A user who can be marked as a recipient of mails (W23.2); never the address or the user name (Q-SEC-5). */
public record MailRecipientResponse(Long id, @Schema(description = "The display name; not unique.") String name,
        @Schema(description = "An inactive user gets no mails.") Boolean active,
        @Schema(description = "Whether the user has an e-mail address; without one no mail can reach them.")
        Boolean hasAddress) {
}
