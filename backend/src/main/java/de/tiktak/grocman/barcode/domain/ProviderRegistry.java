package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.persistence.BarcodeProviderRepository;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Brings the built-in services and the configured ones together with their stored settings (FM-BC-1, FM-BC-6). The only
 * source of a service that can be asked.
 *
 * <p>The row of a service (address, key, time limit), its headers and its paths are read in several statements. They
 * must show one committed state, or a new secret header could be sent to the old address (Q-SEC-9): both readers use a
 * {@code REPEATABLE_READ} transaction, whose statements all see the same state of the database.
 */
@Service
public class ProviderRegistry {

    /** D34 (a), decided by the owner: the contact every service gets unless the administrator names another. */
    public static final String PROJECT_ADDRESS = "https://github.com/takvorian/grocman";
    private static final String APPLICATION = "GrocMan/";
    private static final String CONFIGURED = "configured:";

    private final BarcodeProviderRepository rows;
    private final Map<String, BarcodeLookupProvider> services;
    private final ServiceRequests requests;
    private final ProviderSecrets secrets;
    private final String application;

    ProviderRegistry(BarcodeProviderRepository rows, List<BarcodeLookupProvider> services, ServiceRequests requests,
            ProviderSecrets secrets, BuildProperties build) {
        this.rows = rows;
        this.services = services.stream()
                .collect(Collectors.toMap(BarcodeLookupProvider::identifier, Function.identity()));
        this.requests = requests;
        this.secrets = secrets;
        this.application = APPLICATION + build.getVersion();
    }

    /** The built-in service of a row; empty for a configured one, and for one this version no longer brings. */
    Optional<BarcodeLookupProvider> service(BarcodeProvider row) {
        return Optional.ofNullable(row.getService()).map(services::get);
    }

    /**
     * The active services in their order. Call it outside any transaction, because a request to a service follows; that
     * is up to the caller, only the isolation is checked.
     *
     * @throws IllegalStateException inside a transaction not started as {@code REPEATABLE_READ}
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<ReadyProvider> active() {
        requireOneView();
        return rows.findAllByOrderBySortOrderAscIdAsc().stream().filter(BarcodeProvider::isActive)
                .map(this::ready).flatMap(Optional::stream).toList();
    }

    /**
     * One service, active or not. Call it outside any transaction, as {@link #active()}.
     *
     * @throws NotFoundException 404 when it does not exist
     * @throws IllegalStateException inside a transaction not started as {@code REPEATABLE_READ}
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReadyProvider get(long id) {
        requireOneView();
        return rows.findById(id).flatMap(this::ready).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    /**
     * Refuses every transaction not started as {@code REPEATABLE_READ}: Spring ignores the isolation of a method that
     * joins a transaction of its caller. A joined one of that isolation passes, because it too shows all statements
     * one state, and the settings of a service need no more than that.
     */
    private static void requireOneView() {
        Integer isolation = TransactionSynchronizationManager.getCurrentTransactionIsolationLevel();
        if (isolation == null || isolation != TransactionDefinition.ISOLATION_REPEATABLE_READ) {
            throw new IllegalStateException("The services must be read in a transaction started as REPEATABLE_READ");
        }
    }

    private Optional<ReadyProvider> ready(BarcodeProvider row) {
        Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        row.getHeaders().forEach(header -> headers.put(header.name(), secrets.value(row.getId(), header)));
        boolean headerLost = headers.values().stream().anyMatch(Objects::isNull);
        headers.values().removeIf(Objects::isNull);
        String key = secrets.key(row).orElse(null);
        ProviderAccess access = new ProviderAccess(userAgent(row), Duration.ofSeconds(row.getTimeoutSeconds()), key);
        return (row.isShipped() ? service(row) : Optional.of(configured(row, headers)))
                .map(provider -> new ReadyProvider(row.getId(), row.getVersion(), row.getName(), provider, access,
                        headerLost || provider.needsKey() && key == null,
                        Optional.ofNullable(row.getAddress()).orElse("")));
    }

    private BarcodeLookupProvider configured(BarcodeProvider row, Map<String, String> headers) {
        Map<LookupField, JsonPath> paths = new EnumMap<>(LookupField.class);
        row.getPaths().forEach((field, text) -> JsonPath.parse(text).ifPresent(path -> paths.put(field, path)));
        return new ConfiguredProvider(CONFIGURED + row.getId(), row.getName(), row.getAddress(), headers, paths,
                requests);
    }

    /** D34 (a): application, version and contact, nothing about the installation. */
    private String userAgent(BarcodeProvider row) {
        String contact = Optional.ofNullable(row.getContact()).orElse(PROJECT_ADDRESS);
        return application + " (" + contact.replaceAll("[()\\\\]", " ").strip() + ")";
    }
}
