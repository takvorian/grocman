package de.tiktak.grocman.notification.api;

import de.tiktak.grocman.notification.domain.MailObstacle;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** What the next daily mail to the signed-in user would say, as far as it is known now (W23.2). */
public record DailyMailPreviewResponse(
        @Schema(description = "Whether the next daily mail would be sent, as far as it is known now: nothing "
                + "is in its way and there is something to say. The time of day does not count, nor that there is at "
                + "most one a day: after today's mail it speaks of tomorrow's.")
        Boolean wouldBeSent,
        @Schema(description = "Why the signed-in user would get no mail whatever there is to say. Absent: nothing is "
                + "in the way; without mail there is then nothing new to say.") @Nullable MailObstacle obstacle,
        @Schema(description = "What the mail would say. Absent: nothing. Also there for the obstacles NO_MAIL_SERVER "
                + "and ADDRESS_INVALID, where only the sending would fail.") @Nullable PreviewedMail mail) {

    /** The mail as its recipient would read it. */
    public record PreviewedMail(
            @Schema(description = "Language tag of the texts: that of the recipient, not of the request.")
            String language, String subject,
            @Schema(description = "Plain text: each paragraph is a list of lines.") List<List<String>> paragraphs) {
    }
}
