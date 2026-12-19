package de.tiktak.grocman.i18n.domain;

/** Status of a text in W25.2; labels {@code common.enum.TextStatus.<VALUE>}. */
public enum TextStatus {
    /** The shipped default. */
    DEFAULT,
    /** Changed by the user, or entered where nothing is shipped; "reset" goes back to the default or removes it. */
    MODIFIED,
    /** No text in this language: the English text is used. */
    MISSING
}
