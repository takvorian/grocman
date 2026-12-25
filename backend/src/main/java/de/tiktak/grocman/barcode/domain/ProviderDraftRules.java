package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.ProviderDraft.Header;
import de.tiktak.grocman.barcode.domain.ProviderDraft.Path;
import de.tiktak.grocman.barcode.domain.ProviderSecrets.UsableSecrets;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** Checks the entered settings of a service and names every invalid field at once (FM-BC-6). */
final class ProviderDraftRules {

    private static final String ADDRESS = "address";
    private static final String KEY = "key";
    private static final String HEADERS = "headers";
    private static final String PATHS = "paths";
    /** A header name as HTTP defines it. */
    private static final Pattern HEADER_NAME = Pattern.compile("[A-Za-z0-9!#$%&'*+.^_`|~-]{1,"
            + StoredHeader.NAME_MAX_LENGTH + "}");
    /** What the HTTP client and D34 (a) decide, and what would change the meaning of the request. */
    private static final Set<String> OWN_HEADERS = Set.of("host", "content-length", "content-type",
            "transfer-encoding", "te", "trailer", "connection", "upgrade", "expect", "keep-alive", "user-agent",
            "accept-encoding", "range", "proxy-authorization", "proxy-connection");
    private static final Pattern PRINTABLE_ASCII = Pattern.compile("[\\x21-\\x7E](?:[\\x20-\\x7E]*[\\x21-\\x7E])?");

    private final ProviderDraft draft;
    private final @Nullable BarcodeProvider stored;
    private final UsableSecrets secrets;
    private final List<FieldViolation> violations = new ArrayList<>();

    private ProviderDraftRules(ProviderDraft draft, @Nullable BarcodeProvider stored, UsableSecrets secrets) {
        this.draft = draft;
        this.stored = stored;
        this.secrets = secrets;
    }

    /**
     * @param secrets those the service has and that can be kept: one that no longer decrypts is missing (Q-SEC-9)
     * @throws ValidationException 400 naming the fields
     */
    static void checkConfigured(ProviderDraft draft, @Nullable BarcodeProvider stored, UsableSecrets secrets) {
        ProviderDraftRules rules = new ProviderDraftRules(draft, stored, secrets);
        rules.checkContact();
        rules.checkAddress();
        rules.checkHeaders();
        rules.checkPaths();
        rules.finish();
    }

    /**
     * Of a shipped service only the settings every service has can change.
     *
     * @param needsKey whether it has a key at all
     * @throws ValidationException 400 naming the fields
     */
    static void checkShipped(ProviderDraft draft, BarcodeProvider stored, boolean needsKey) {
        ProviderDraftRules rules = new ProviderDraftRules(draft, stored, UsableSecrets.NONE);
        rules.checkContact();
        rules.checkKeyText();
        rules.fixed("name", !draft.name().strip().equals(stored.getName()));
        rules.fixed(ADDRESS, draft.address() != null);
        rules.fixed(KEY, !needsKey && rules.sendsKey());
        rules.fixed(HEADERS, !draft.headers().isEmpty());
        rules.fixed(PATHS, !draft.paths().isEmpty());
        rules.finish();
    }

    private void fixed(String field, boolean changed) {
        check(field, ErrorCodes.FIELD_PROVIDER_VALUE_FIXED, !changed);
    }

    private void finish() {
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    private void check(String field, String code, boolean valid) {
        if (!valid) {
            violations.add(new FieldViolation(field, code));
        }
    }

    private boolean sendsKey() {
        return draft.key().isPresent() && draft.key().value() != null;
    }

    private void checkContact() {
        check("contact", ErrorCodes.FIELD_NOT_PRINTABLE_ASCII, draft.contact() == null || isPrintable(draft.contact()));
    }

    private void checkKeyText() {
        check(KEY, ErrorCodes.FIELD_NOT_PRINTABLE_ASCII, !sendsKey() || isPrintable(draft.key().value()));
    }

    private static boolean isPrintable(String text) {
        return PRINTABLE_ASCII.matcher(text).matches();
    }

    private void checkAddress() {
        checkKeyText();
        if (draft.address() == null) {
            check(ADDRESS, ErrorCodes.FIELD_REQUIRED, false);
            return;
        }
        ServiceAddress.violation(draft.address()).ifPresent(code -> check(ADDRESS, code, false));
        boolean keeps = !draft.key().isPresent() && secrets.key();
        check(KEY, ErrorCodes.FIELD_REQUIRED, !ServiceAddress.needsKey(draft.address()) || sendsKey() || keeps);
        check(KEY, ErrorCodes.FIELD_SECRET_REENTER, !keeps || isSameServer());
    }

    /**
     * A stored secret goes only to the server it was entered for. Otherwise whoever may change the address, but not see
     * the key, could have it sent to a server of their own.
     */
    private boolean isSameServer() {
        return stored != null && stored.getAddress() != null
                && ServiceAddress.violation(draft.address()).isEmpty()
                && ServiceAddress.origin(draft.address()).equals(ServiceAddress.origin(stored.getAddress()));
    }

    private void checkHeaders() {
        Set<String> names = new HashSet<>();
        for (int index = 0; index < draft.headers().size(); index++) {
            Header header = draft.headers().get(index);
            String place = HEADERS + "[" + index + "].";
            String name = header.name().toLowerCase(Locale.ROOT);
            check(place + "name", ErrorCodes.FIELD_HEADER_NAME_INVALID,
                    HEADER_NAME.matcher(header.name()).matches() && !OWN_HEADERS.contains(name));
            check(place + "name", ErrorCodes.FIELD_DUPLICATE, names.add(name));
            checkHeaderValue(place + "value", header);
        }
    }

    private void checkHeaderValue(String field, Header header) {
        if (header.value().isPresent()) {
            check(field, ErrorCodes.FIELD_NOT_PRINTABLE_ASCII, isPrintable(header.value().value()));
            return;
        }
        boolean known = secrets.headerNames().contains(header.name());
        check(field, ErrorCodes.FIELD_REQUIRED, known);
        check(field, ErrorCodes.FIELD_SECRET_REENTER, !known || isSameServer());
    }

    private void checkPaths() {
        Set<LookupField> fields = new HashSet<>();
        for (int index = 0; index < draft.paths().size(); index++) {
            Path path = draft.paths().get(index);
            String place = PATHS + "[" + index + "].";
            check(place + "field", ErrorCodes.FIELD_DUPLICATE, fields.add(path.field()));
            check(place + "path", ErrorCodes.FIELD_JSON_PATH_INVALID, JsonPath.parse(path.path()).isPresent());
        }
        check(PATHS, ErrorCodes.FIELD_REQUIRED, fields.contains(LookupField.NAME));
    }
}
