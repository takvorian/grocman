package de.tiktak.grocman.importing.domain;

import java.util.Map;
import java.util.Set;

/**
 * What to import and how (W26.2).
 *
 * @param answers to the questions of a preview, by {@link ImportQuestion#key()}; empty for a preview
 */
public record ImportRequest(Set<ImportScope> scopes, ImportBehaviour behaviour, Map<String, String> answers) {
}
