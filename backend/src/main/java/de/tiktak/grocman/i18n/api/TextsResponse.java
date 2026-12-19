package de.tiktak.grocman.i18n.api;

import java.util.List;

/** The texts as saved or reset, in the order of the request. */
public record TextsResponse(List<TextResponse> texts) {
}
