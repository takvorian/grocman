package de.tiktak.grocman.notification.domain;

import java.util.List;

/**
 * What a mail says, in no language yet (FM-N-4). Mails are plain text.
 *
 * @param paragraphs each a list of lines; an empty line separates two paragraphs
 */
public record MailContent(MailText subject, List<List<MailText>> paragraphs) {

    public MailContent {
        paragraphs = paragraphs.stream().map(List::copyOf).toList();
    }
}
