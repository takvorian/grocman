package de.tiktak.grocman.importing.domain;

/**
 * An answer and what it was given about: it counts again only for the same question about the same thing. Another
 * record can have the number of the one that was asked about, in this Grocy or in another.
 *
 * @param subject {@link ImportQuestion#subject()}
 */
record GivenAnswer(String subject, String answer) {
}
