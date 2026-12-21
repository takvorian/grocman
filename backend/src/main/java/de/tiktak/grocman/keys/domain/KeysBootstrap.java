package de.tiktak.grocman.keys.domain;

import de.tiktak.grocman.common.domain.StartupAttempts;
import de.tiktak.grocman.common.text.InstallationLanguage;
import de.tiktak.grocman.keys.persistence.BookingKeyRepository;
import de.tiktak.grocman.keys.persistence.KeyTypeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Shipped key types and keys (FM-K-2, FM-K-4, Q-I18N-7), run at every start.
 *
 * <p>First installation means: no shipped key type exists yet. Then all of them ({@link ShippedKeyType}) are created
 * in one transaction, named in the installation language. Afterwards they are user data: the system key types cannot
 * be deleted and therefore prove that the installation happened, so renamed types keep their names and a deleted
 * "product tags" type does not come back at the next start.
 *
 * <p>Instances starting at once on an empty database all try to create the data; the unique constraints let only one
 * transaction commit. The others repeat their attempt ({@link StartupAttempts}), find the data and change nothing.
 */
@Service
public class KeysBootstrap {

    private static final Logger LOG = LoggerFactory.getLogger(KeysBootstrap.class);

    private final KeyTypeRepository keyTypes;
    private final BookingKeyRepository keys;
    private final InstallationLanguage installationLanguage;
    private final StartupAttempts attempts;

    KeysBootstrap(KeyTypeRepository keyTypes, BookingKeyRepository keys, InstallationLanguage installationLanguage,
            PlatformTransactionManager transactionManager) {
        this.keyTypes = keyTypes;
        this.keys = keys;
        this.installationLanguage = installationLanguage;
        this.attempts = new StartupAttempts(transactionManager);
    }

    /**
     * Creates the shipped data at the first installation.
     *
     * @throws IllegalStateException when the data is neither there nor could be created (see {@link StartupAttempts})
     */
    public void initialize() {
        attempts.run("the shipped key types", this::createOnFirstInstallation);
    }

    private void createOnFirstInstallation() {
        if (keyTypes.existsByShippedKeyIsNotNull()) {
            return;
        }
        for (ShippedKeyType shipped : ShippedKeyType.values()) {
            KeyType type = keyTypes.save(KeyType.shipped(shipped, installationLanguage.text(shipped.textKey())));
            int sortOrder = 0;
            for (ShippedKey key : shipped.keys()) {
                keys.save(BookingKey.shipped(type, key, installationLanguage.text(key.textKey()),
                        ++sortOrder));
            }
        }
        keyTypes.flush();
        LOG.info("Created the shipped key types in the installation language {}",
                installationLanguage.locale().toLanguageTag());
    }
}
