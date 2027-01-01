package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.domain.CommittedSnapshot;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.ShippedTexts;
import de.tiktak.grocman.common.text.TextPattern;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * The texts of the database (Q-I18N-1, FM-N-4); replaces the default {@code PropertiesMessageResolver} of
 * {@code common}. Reads use an immutable {@link TextSnapshot} and do not touch the database while it is current.
 *
 * <p>Refresh (W25.5): a change to texts or languages ({@link TextsChanged}, published inside the changing transaction)
 * outdates the snapshot with its commit, by the rules of {@link CommittedSnapshot}. The next read outside any
 * transaction loads a new one in a read-only transaction of its own, so a request right after a committed change
 * always sees it (read your own write). A read inside a transaction meanwhile reads the texts once through that
 * transaction and keeps them for it alone, so a check inside a transaction (such as the language of a profile change)
 * sees a change committed a moment ago too.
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
    private final Clock clock;
    /** Every request reads texts outside a transaction, so nothing is loaded before the next read. */
    private final CommittedSnapshot<TextSnapshot> current;

    DatabaseMessageResolver(ShippedTextSynchronizer synchronizer, TextSnapshotLoader loader, Clock clock) {
        this.synchronizer = synchronizer;
        this.clock = clock;
        this.current = new CommittedSnapshot<>("texts", CommittedSnapshot.Refresh.AT_NEXT_READ, loader::load);
    }

    /** Start-up sync of the shipped texts, then the first snapshot. */
    @Override
    public void afterPropertiesSet() {
        Instant start = clock.instant();
        synchronizer.synchronize(ShippedTexts.fromClasspath());
        refresh();
        LOG.info("Texts ready after {} ms", Duration.between(start, clock.instant()).toMillis());
    }

    /**
     * Loads a new snapshot now, waiting for a load in progress. For the start and for tests that change the tables
     * directly; call it outside any transaction.
     */
    public void refresh() {
        current.load();
    }

    /** Published inside the transaction that changes texts or languages; a change published without one is committed. */
    @EventListener
    public void onTextsChanged(TextsChanged event) {
        current.changed();
    }

    /** The current snapshot; reloaded first when a change was committed since it was loaded (see class comment). */
    public TextSnapshot snapshot() {
        return current.get();
    }

    /**
     * The text in the language of {@code locale} (exact tag, then its base language, then English, among the active
     * languages); the key itself when no language has it. Placeholders are replaced literally ({@link TextPattern}).
     */
    @Override
    public String resolve(String key, Locale locale, Object... args) {
        return snapshot().text(key, locale).map(text -> TextPattern.fill(text, args)).orElse(key);
    }

    /** The active languages and English; read from the snapshot. */
    @Override
    public Set<Locale> supportedLocales() {
        return snapshot().supportedLocales();
    }

    /** The default language if it is active, else English; read from the snapshot. */
    @Override
    public Locale defaultLocale() {
        return snapshot().defaultLocale();
    }
}
