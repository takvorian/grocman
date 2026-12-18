package de.tiktak.grocman.keys.domain;

import de.tiktak.grocman.common.text.InstallationLanguage;
import de.tiktak.grocman.keys.persistence.BookingKeyRepository;
import de.tiktak.grocman.keys.persistence.KeyTypeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Shipped key types and keys (FM-K-2, FM-K-4, Q-I18N-7), run at every start.
 *
 * <p>First installation means: no shipped key type exists yet. Then all of them ({@link ShippedKeyType}) are created
 * in one transaction, named in the installation language. Afterwards they are user data: the system key types cannot
 * be deleted and therefore prove that the installation happened, so renamed types keep their names and a deleted
 * "product tags" type does not come back at the next start.
 *
 * <p>Two instances starting at once on an empty database both try to create the data; the unique constraints let only
 * one transaction commit. The other one fails, retries once, finds the data and changes nothing.
 */
@Service
public class KeysBootstrap {

    private static final Logger LOG = LoggerFactory.getLogger(KeysBootstrap.class);

    private final KeyTypeRepository keyTypes;
    private final BookingKeyRepository keys;
    private final InstallationLanguage installationLanguage;
    private final TransactionTemplate transactions;

    KeysBootstrap(KeyTypeRepository keyTypes, BookingKeyRepository keys, InstallationLanguage installationLanguage,
            PlatformTransactionManager transactionManager) {
        this.keyTypes = keyTypes;
        this.keys = keys;
        this.installationLanguage = installationLanguage;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** Creates the shipped data at the first installation; retries once when a concurrent start created it. */
    public void initialize() {
        try {
            transactions.executeWithoutResult(status -> createOnFirstInstallation());
        } catch (DataIntegrityViolationException | ConcurrencyFailureException concurrentStart) {
            LOG.info("Another instance created the shipped key types at the same time; checking again");
            transactions.executeWithoutResult(status -> createOnFirstInstallation());
        }
    }

    private void createOnFirstInstallation() {
        if (keyTypes.existsByShippedKeyIsNotNull()) {
            return;
        }
        for (ShippedKeyType shipped : ShippedKeyType.values()) {
            KeyType type = keyTypes.save(KeyType.shipped(shipped, installationLanguage.text(shipped.textKey())));
            int sortOrder = 0;
            for (ShippedKeyType.ShippedKey key : shipped.keys()) {
                keys.save(new BookingKey(type, installationLanguage.text(shipped.keyTextKey(key)), key.color(),
                        ++sortOrder));
            }
        }
        keyTypes.flush();
        LOG.info("Created the shipped key types in the installation language {}",
                installationLanguage.locale().toLanguageTag());
    }
}
