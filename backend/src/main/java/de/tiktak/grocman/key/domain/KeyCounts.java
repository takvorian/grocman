package de.tiktak.grocman.key.domain;

/** Number of keys of a key type and of their uses (W22.1, FM-K-3). */
record KeyCounts(long keys, long uses) {

    static final KeyCounts NONE = new KeyCounts(0, 0);

    KeyCounts plus(KeyCounts other) {
        return new KeyCounts(keys + other.keys, uses + other.uses);
    }
}
