package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.barcode.domain.NetworkScope;
import de.tiktak.grocman.barcode.domain.SecretMask;
import de.tiktak.grocman.barcode.domain.WebAnswer;
import de.tiktak.grocman.barcode.domain.WebCall;
import de.tiktak.grocman.barcode.domain.WebFailure;
import de.tiktak.grocman.barcode.domain.WebRequests;
import de.tiktak.grocman.file.domain.FileService;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.util.UriUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;

/**
 * Reads one Grocy through its REST API; it can only read. Every failure is a {@link GrocyFailure}. Nothing Grocy says
 * about an error is passed on, the key goes into the header only, and texts of Grocy that repeat it are masked.
 */
final class GrocyClient {

    static final String KEY_HEADER = "GROCY-API-KEY";
    static final int PAGE_SIZE = 1000;
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final Duration CHECK_TIMEOUT = Duration.ofSeconds(10);

    private static final String SYSTEM_INFO = "/api/system/info";
    private static final String SYSTEM_TIME = "/api/system/time";
    private static final String CONFIG = "/api/system/config";
    private static final String PICTURE = "/api/files/productpictures/";
    private static final String KILOJOULES = "kJ";
    private static final String CHANGED_TIME = "/api/system/db-changed-time";
    /** Behind the last row read: an {@code offset} would skip a row when one before it is deleted meanwhile. */
    private static final String PAGE = "/api/objects/%s?query%%5B%%5D=id%%3E%d&order=id%%3Aasc&limit=%d";

    private final WebRequests web;
    private final ObjectReader json;
    private final String address;
    private final String key;
    private final SecretMask mask;

    /** @param address with the path of Grocy, without {@code /} at the end */
    GrocyClient(WebRequests web, ObjectReader json, String address, String key) {
        this.web = web;
        this.json = json;
        this.address = address;
        this.key = key;
        this.mask = new SecretMask(key, Map.of());
    }

    /** The address it reads from, as it may be stored and shown. */
    String address() {
        return mask.hide(address);
    }

    /** {@code GET /api/system/info}; {@link GrocyConnectionStatus#NOT_GROCY} for anything but that answer. */
    JsonNode systemInfo() {
        JsonNode info;
        try {
            info = get(SYSTEM_INFO, CHECK_TIMEOUT);
        } catch (GrocyFailure failure) {
            boolean unknownPath = Integer.valueOf(HttpStatus.NOT_FOUND.value()).equals(failure.httpStatus());
            throw unknownPath ? new GrocyFailure(GrocyConnectionStatus.NOT_GROCY) : failure;
        }
        if (!info.path("grocy_version").isObject()) {
            throw new GrocyFailure(GrocyConnectionStatus.NOT_GROCY);
        }
        return info;
    }

    /** The time zone Grocy writes its times in. */
    Optional<String> timeZone() {
        return textOf(SYSTEM_TIME, "timezone");
    }

    /** When Grocy was last changed, to the second; for comparing only. */
    Optional<String> changedTime() {
        return textOf(CHANGED_TIME, "changed_time");
    }

    /** Whether Grocy shows the energy of its products in kJ; it is stored as it was entered. */
    boolean measuresEnergyInKilojoules() {
        return textOf(CONFIG, "ENERGY_UNIT").filter(KILOJOULES::equalsIgnoreCase).isPresent();
    }

    private Optional<String> textOf(String path, String property) {
        JsonNode value = get(path, CHECK_TIMEOUT).path(property);
        return value.isString() ? Optional.of(mask.hide(value.stringValue())) : Optional.empty();
    }

    /** All rows of a table in the order of their numbers, read page by page. */
    List<GrocyRow> rows(String table) {
        List<GrocyRow> rows = new ArrayList<>();
        int size = PAGE_SIZE;
        long last = 0;
        while (true) {
            List<GrocyRow> page;
            try {
                page = page(table, last, size);
            } catch (GrocyFailure failure) {
                if (failure.status() != GrocyConnectionStatus.TOO_LARGE || size == 1) {
                    throw failure;
                }
                size = size / 2;
                continue;
            }
            rows.addAll(page);
            if (page.size() < size) {
                return rows;
            }
            last = page.getLast().id();
        }
    }

    /** Refuses rows out of order: with them the next page could be the same one for ever. */
    private List<GrocyRow> page(String table, long after, int size) {
        JsonNode answer = get(PAGE.formatted(table, after, size), TIMEOUT);
        if (!answer.isArray()) {
            throw new GrocyFailure(GrocyConnectionStatus.NOT_GROCY);
        }
        List<GrocyRow> page = new ArrayList<>();
        long previous = after;
        for (JsonNode row : answer) {
            OptionalLong id = GrocyRow.idOf(row);
            if (id.isEmpty() || id.getAsLong() <= previous) {
                throw new GrocyFailure(GrocyConnectionStatus.NOT_GROCY);
            }
            previous = id.getAsLong();
            page.add(new GrocyRow(previous, row, mask));
        }
        return page;
    }

    /**
     * The picture of a product as it was uploaded, whatever it is. Grocy answers an unknown name with 404, and a name
     * whose Base64 contains a slash with nothing.
     *
     * @param fileName {@code picture_file_name}
     */
    byte[] productPicture(String fileName) {
        String name = Base64.getEncoder().encodeToString(fileName.getBytes(StandardCharsets.UTF_8));
        return bytes(PICTURE + UriUtils.encodePathSegment(name, StandardCharsets.UTF_8), TIMEOUT,
                FileService.MAX_SIZE_BYTES, "*/*");
    }

    private JsonNode get(String path, Duration timeout) {
        return parsed(bytes(path, timeout, MAX_BYTES, "application/json"));
    }

    private byte[] bytes(String path, Duration timeout, int maxBytes, String accept) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Grocy must not be read inside a transaction");
        }
        WebAnswer answer;
        try {
            answer = web.get(new WebCall(URI.create(address + path), Map.of(KEY_HEADER, key, "Accept",
                    accept, "User-Agent", "GrocMan"), NetworkScope.HOME_NETWORK, timeout, maxBytes));
        } catch (IllegalArgumentException noAddress) {
            throw new GrocyFailure(GrocyConnectionStatus.ADDRESS_REFUSED);
        } catch (WebFailure failure) {
            throw new GrocyFailure(switch (failure.reason()) {
                case TIMEOUT -> GrocyConnectionStatus.TIMEOUT;
                case TOO_LARGE -> GrocyConnectionStatus.TOO_LARGE;
                case ADDRESS_REFUSED -> GrocyConnectionStatus.ADDRESS_REFUSED;
                default -> GrocyConnectionStatus.UNREACHABLE;
            });
        }
        GrocyConnectionStatus refused = refusal(answer.status());
        if (refused != null) {
            throw new GrocyFailure(refused, answer.status(), null);
        }
        return answer.body();
    }

    private static @Nullable GrocyConnectionStatus refusal(int status) {
        if (status == HttpStatus.OK.value()) {
            return null;
        }
        if (status == HttpStatus.UNAUTHORIZED.value() || status == HttpStatus.FORBIDDEN.value()) {
            return GrocyConnectionStatus.ACCESS_REFUSED;
        }
        HttpStatus.Series series = HttpStatus.Series.resolve(status);
        return series == HttpStatus.Series.REDIRECTION ? GrocyConnectionStatus.REDIRECTED
                : GrocyConnectionStatus.HTTP_ERROR;
    }

    private JsonNode parsed(byte[] body) {
        try {
            JsonNode answer = json.readTree(body);
            if (answer != null && answer.isContainer()) {
                return answer;
            }
        } catch (JacksonException noJson) {
            // an HTML page, for example: says the same as an empty answer
        }
        throw new GrocyFailure(GrocyConnectionStatus.NOT_GROCY);
    }
}
