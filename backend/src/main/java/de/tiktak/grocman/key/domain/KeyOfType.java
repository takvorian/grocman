package de.tiktak.grocman.key.domain;

/** A key and its key type (query result: counts of keys and uses per key type). */
public record KeyOfType(Long keyId, Long keyTypeId) {
}
