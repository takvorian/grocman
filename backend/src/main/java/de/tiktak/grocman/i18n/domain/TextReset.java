package de.tiktak.grocman.i18n.domain;

/**
 * A text to reset to its shipped default (W25.2).
 *
 * @param version the version read
 */
public record TextReset(String key, String language, Long version) {
}
