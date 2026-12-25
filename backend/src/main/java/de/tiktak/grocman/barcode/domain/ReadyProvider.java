package de.tiktak.grocman.barcode.domain;

/**
 * A service ready to be asked: the settings of its row, decrypted, without a database connection.
 *
 * @param version of its settings: an answer is only as good as they are ({@link LookupCache})
 * @param lacksSecret a key or header value it needs is missing or no longer decrypts: it cannot be asked
 * @param address the configured address, empty for a shipped service
 */
public record ReadyProvider(long id, long version, String name, BarcodeLookupProvider provider, ProviderAccess access,
        boolean lacksSecret, String address) {
}
