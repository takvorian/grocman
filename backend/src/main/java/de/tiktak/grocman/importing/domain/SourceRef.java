package de.tiktak.grocman.importing.domain;

/**
 * A record as the source names it.
 *
 * @param externalId its number there
 */
record SourceRef(ImportEntity entity, String externalId, String name) {

    SourceRef {
        name = LogText.shortened(name);
    }

    static SourceRef of(ImportEntity entity, long externalId, String name) {
        return new SourceRef(entity, Long.toString(externalId), name);
    }
}
