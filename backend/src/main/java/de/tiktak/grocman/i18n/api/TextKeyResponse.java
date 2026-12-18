package de.tiktak.grocman.i18n.api;

import java.util.List;

/** One row of the W25.1 table: a key and its texts in the shown languages, English first. */
public record TextKeyResponse(String key, List<TextResponse> texts) {
}
