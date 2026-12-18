package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.text.MessageResolver;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The texts of the database (Q-I18N-1, FM-N-4); replaces the default {@code PropertiesMessageResolver} of
 * {@code common}. Reads never touch the database: they use an immutable {@link TextSnapshot} that is replaced as a
 * whole after every committed change ({@link TextsChanged}) and after the start-up sync.
 *
 * <p>The start-up sync ({@link ShippedTextSynchronizer}) runs when this bean is initialised: after Liquibase (the
 * repositories need the entity manager factory, which waits for it), before any other bean can resolve a text (for
 * example the shipped role names of the security bootstrap) and before the web server accepts requests.
 *
 * <p>Limit: the snapshot lives in this process. A second application instance on the same database would not notice
 * changes made through the first one until its next restart. GrocMan is deployed as a single instance.
 */
@Component
public class DatabaseMessageResolver implements MessageResolver, InitializingBean {

    private static final Logger LOG = LoggerFactory.getLogger(DatabaseMessageResolver.class);

    private final ShippedTextSynchronizer synchronizer;
    private final TextSnapshotLoader loader;
    private final Clock clock;
    private volatile TextSnapshot snapshot;

    DatabaseMessageResolver(ShippedTextSynchronizer synchronizer, TextSnapshotLoader loader, Clock clock) {
        this.synchronizer = synchronizer;
        this.loader = loader;
        this.clock = clock;
    }

    /** Start-up sync of the shipped texts, then the first snapshot. */
    @Override
    public void afterPropertiesSet() {
        Instant start = clock.instant();
        synchronizer.synchronize(ShippedTexts.fromClasspath());
        refresh();
        LOG.info("Texts ready after {} ms", Duration.between(start, clock.instant()).toMillis());
    }

    /** Replaces the snapshot by the committed state; serialised, so the last refresh wins with the newest state. */
    public synchronized void refresh() {
        snapshot = loader.load();
    }

    /** After the commit of a change to texts or languages (W25.5: visible with the next load). */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTextsChanged(TextsChanged event) {
        refresh();
    }

    /** The current snapshot. */
    public TextSnapshot snapshot() {
        return snapshot;
    }

    /**
     * The text in the language of {@code locale} (exact tag, then its base language, then English, among the active
     * languages); the key itself when no language has it. Placeholders are replaced literally ({@link TextPattern}).
     */
    @Override
    public String resolve(String key, Locale locale, Object... args) {
        return snapshot.text(key, locale).map(text -> TextPattern.fill(text, args)).orElse(key);
    }

    /** The active languages and English; read from the snapshot. */
    @Override
    public Set<Locale> supportedLocales() {
        return snapshot.supportedLocales();
    }
}
