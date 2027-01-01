package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.barcode.domain.WebRequests;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.json.ExternalJson;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.domain.SettingsView;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;

/** The Grocy named in the settings: checks it (W26.2) and opens it for reading. */
@Component
public class GrocyAccess {

    /** What a header can carry. */
    private static final Pattern USABLE_KEY = Pattern.compile("[\\x21-\\x7E]+");
    private static final Pattern TRAILING_SLASHES = Pattern.compile("/+$");

    private final WebRequests web;
    private final SettingsService settings;
    private final ObjectReader json;

    GrocyAccess(WebRequests web, SettingsService settings, ExternalJson json) {
        this.web = web;
        this.settings = settings;
        this.json = json.mapper().reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    }

    /** A Grocy that answers and has a supported version. */
    record OpenGrocy(GrocyClient client, GrocyVersion version, JsonNode info) {
    }

    /** Asks Grocy who it is. A failed check is a result, not an error; never called inside a transaction. */
    public GrocyConnectionResult check() {
        try {
            OpenGrocy grocy = open();
            return new GrocyConnectionResult(GrocyConnectionStatus.OK, null, grocy.version().toString(),
                    releaseDate(grocy.info()), timeZone(grocy.client()), grocy.version().isNewerThanTested());
        } catch (GrocyFailure failure) {
            return GrocyConnectionResult.failed(failure);
        }
    }

    /** @throws GrocyFailure when it cannot be used */
    OpenGrocy open() {
        SettingsView stored = settings.view(); // Q-SEC-9: the key goes only to the address it was saved with
        String address = TRAILING_SLASHES.matcher(stored.value(GrocySettings.ADDRESS)).replaceAll("");
        if (address.isEmpty()) {
            throw new GrocyFailure(GrocyConnectionStatus.NO_ADDRESS);
        }
        String key = stored.secret(GrocySettings.API_KEY).map(String::strip).filter(text -> !text.isEmpty())
                .orElseThrow(() -> new GrocyFailure(GrocyConnectionStatus.NO_KEY));
        if (!USABLE_KEY.matcher(key).matches()) {
            throw new GrocyFailure(GrocyConnectionStatus.KEY_UNUSABLE);
        }
        GrocyClient client = new GrocyClient(web, json, address, key);
        JsonNode info = client.systemInfo();
        GrocyVersion version = GrocyVersion.parse(info.path("grocy_version").path("Version").asString(""))
                .orElseThrow(() -> new GrocyFailure(GrocyConnectionStatus.VERSION_NOT_SUPPORTED));
        if (!version.isSupported()) {
            throw new GrocyFailure(GrocyConnectionStatus.VERSION_NOT_SUPPORTED, null, version);
        }
        return new OpenGrocy(client, version, info);
    }

    /** The refusal of a request that needs Grocy; the connection check tells more. */
    static BusinessRuleException refusal(GrocyFailure failure) {
        return switch (failure.status()) {
            case NO_ADDRESS, NO_KEY -> new BusinessRuleException(ErrorCodes.GROCY_NOT_CONFIGURED);
            case VERSION_NOT_SUPPORTED -> new BusinessRuleException(ErrorCodes.GROCY_VERSION_NOT_SUPPORTED,
                    GrocyVersion.OLDEST.toString());
            default -> new BusinessRuleException(ErrorCodes.GROCY_NOT_READABLE);
        };
    }

    private static @Nullable LocalDate releaseDate(JsonNode info) {
        try {
            return LocalDate.parse(info.path("grocy_version").path("ReleaseDate").asString(""));
        } catch (DateTimeParseException unknown) {
            return null;
        }
    }

    /** Only shown: a Grocy that does not say it is connected all the same. */
    private static @Nullable String timeZone(GrocyClient client) {
        try {
            return client.timeZone().map(LogText::shortened).orElse(null);
        } catch (GrocyFailure unknown) {
            return null;
        }
    }
}
