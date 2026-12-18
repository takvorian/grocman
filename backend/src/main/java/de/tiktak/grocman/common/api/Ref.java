package de.tiktak.grocman.common.api;

/** Reference to another record in a response (API-C-8): number and display name, e.g. {@code { "id": 12, "name": "Fridge" }}. */
public record Ref(Long id, String name) {
}
