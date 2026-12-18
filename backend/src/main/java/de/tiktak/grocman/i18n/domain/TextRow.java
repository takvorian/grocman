package de.tiktak.grocman.i18n.domain;

/** Key, language code and text of one {@link UiText}, read without the entity. */
public record TextRow(String key, String language, String content) {
}
