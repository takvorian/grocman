package de.tiktak.grocman.importing.domain;

/** What the products of Grocy and their conversions are in GrocMan: a preview has only planned them. */
record ImportedProducts(ProductPlan plan, ProductConversions conversions) {
}
