package de.tiktak.grocman.i18n.domain;

import java.util.List;

/** One row of the W25 table: a key and its text in each shown language. */
public record TextKeyEntries(String key, List<TextEntry> texts) {

    public TextKeyEntries {
        texts = List.copyOf(texts);
    }
}
