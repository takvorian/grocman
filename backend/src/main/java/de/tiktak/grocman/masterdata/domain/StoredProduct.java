package de.tiktak.grocman.masterdata.domain;

/** A product as stored, in the form it is entered in. */
public record StoredProduct(long id, long version, ProductDraft draft) {
}
