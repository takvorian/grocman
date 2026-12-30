package de.tiktak.grocman.importing.api;

/**
 * A possible answer.
 *
 * @param choice what is sent as answer
 * @param label in the language of the request
 */
public record ImportChoiceResponse(String choice, String label) {
}
