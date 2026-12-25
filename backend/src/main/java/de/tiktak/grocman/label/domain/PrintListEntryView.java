package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.masterdata.domain.ProductLabel;

/** A product in the print list with what its label shows (W27.1). */
public record PrintListEntryView(long id, long version, ProductLabel product, int copies) {
}
