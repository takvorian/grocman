package de.tiktak.grocman.i18n.domain;

/**
 * An area of text keys (W25.1 filter): scope and second key segment, {@code web.login} → {@code WEB}, {@code login},
 * with the number of keys in it.
 */
public record TextArea(KeyScope scope, String area, long keys) {
}
