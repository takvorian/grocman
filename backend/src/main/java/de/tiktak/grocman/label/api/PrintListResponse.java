package de.tiktak.grocman.label.api;

import java.util.List;

/**
 * The print list of the signed-in user (W27.6), always complete.
 *
 * @param entries in the order they were added
 * @param totalLabels sum of all copies (W27.2)
 */
public record PrintListResponse(List<PrintListEntryResponse> entries, Integer totalLabels) {
}
