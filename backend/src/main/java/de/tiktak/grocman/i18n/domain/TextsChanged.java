package de.tiktak.grocman.i18n.domain;

/** Published inside a transaction that changed texts or languages; the snapshot is replaced after its commit. */
public record TextsChanged() {
}
