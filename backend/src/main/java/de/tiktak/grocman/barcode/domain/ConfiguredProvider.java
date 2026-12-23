package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Failed;
import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.barcode.domain.LookupOutcome.NotFound;
import de.tiktak.grocman.barcode.domain.ServiceRequests.JsonAnswer;
import de.tiktak.grocman.masterdata.domain.NutritionValues;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * A service with JSON answers that an administrator described instead of programming it (FM-BC-6): an address, headers
 * and a JSON path per field. HTTP 404 and an answer without a name are "not found" (D34 (f)).
 */
final class ConfiguredProvider implements BarcodeLookupProvider {

    private static final String HIDDEN = "***";

    private final String identifier;
    private final String displayName;
    private final String address;
    private final Map<String, String> headers;
    private final Map<LookupField, JsonPath> paths;
    private final ServiceRequests requests;

    /** @param headers names and plain values; the values are secrets */
    ConfiguredProvider(String identifier, String displayName, String address, Map<String, String> headers,
            Map<LookupField, JsonPath> paths, ServiceRequests requests) {
        this.identifier = identifier;
        this.displayName = displayName;
        this.address = address;
        this.headers = Map.copyOf(headers);
        this.paths = Map.copyOf(paths);
        this.requests = requests;
    }

    @Override
    public String identifier() {
        return identifier;
    }

    @Override
    public String displayName() {
        return displayName;
    }

    @Override
    public boolean needsKey() {
        return ServiceAddress.needsKey(address);
    }

    @Override
    public ProviderAnswer lookup(String barcode, ProviderAccess access) {
        Map<LookupField, String> values = new EnumMap<>(LookupField.class);
        ProviderAnswer answer = requests.ask(ServiceAddress.fill(address, barcode, access.key()), headers,
                NetworkScope.HOME_NETWORK, access, text -> withoutSecrets(text, access.key()),
                json -> outcome(json, values));
        return new ProviderAnswer(answer.outcome(), answer.raw(), values);
    }

    /** The key and the header values as sent, percent-encoded and as JSON writes a slash. */
    private String withoutSecrets(String text, @Nullable String key) {
        List<String> secrets = new ArrayList<>(headers.values());
        if (key != null) {
            secrets.add(key);
        }
        String clean = text;
        for (String secret : secrets) {
            clean = clean.replace(secret, HIDDEN).replace(ServiceAddress.percentEncoded(secret), HIDDEN)
                    .replace(secret.replace("/", "\\/"), HIDDEN);
        }
        return clean;
    }

    private LookupOutcome outcome(JsonAnswer answer, Map<LookupField, String> values) {
        if (answer.status() == ServiceRequests.NOT_FOUND) {
            return new NotFound();
        }
        if (answer.root().isMissingNode()) {
            return new Failed(LookupFailure.NOT_READABLE);
        }
        paths.forEach((field, path) -> path.find(answer.root()).flatMap(node -> text(field, node))
                .ifPresent(text -> values.put(field, text)));
        String name = values.get(LookupField.NAME);
        return name == null ? new NotFound() : new Found(product(name, values));
    }

    /** The value itself, or the first of a list ({@code "images": ["https://…", …]}). */
    private static Optional<String> text(LookupField field, JsonNode node) {
        JsonNode value = node.isArray() ? node.path(0) : node;
        if (!value.isValueNode()) {
            return Optional.empty();
        }
        String text = value.asString("");
        return switch (field) {
            case PICTURE, PRODUCT_PAGE -> ServiceTexts.webAddress(text);
            case NAME -> ServiceTexts.line(text, ServiceProduct.NAME_MAX_LENGTH);
            default -> ServiceTexts.line(text, ServiceProduct.TEXT_MAX_LENGTH);
        };
    }

    private static ServiceProduct product(String name, Map<LookupField, String> values) {
        String content = values.get(LookupField.CONTENT);
        boolean inMillilitres = content != null && ContentText.read(content).filter(ContentText.Content::isVolume)
                .isPresent();
        String category = values.get(LookupField.CATEGORY);
        return new ServiceProduct(name, values.get(LookupField.BRAND), content,
                category == null ? List.of() : List.of(category), nutrition(values, inMillilitres).orElse(null),
                values.get(LookupField.PICTURE), values.get(LookupField.PRODUCT_PAGE));
    }

    private static Optional<ServiceNutrition> nutrition(Map<LookupField, String> values, boolean inMillilitres) {
        return NutritionOfService.of(inMillilitres, new NutritionValues(
                NutritionOfService.kcal(number(values, LookupField.ENERGY_KCAL),
                        number(values, LookupField.ENERGY_KJ)),
                number(values, LookupField.FAT), number(values, LookupField.SATURATED_FAT),
                number(values, LookupField.CARBOHYDRATES), number(values, LookupField.SUGAR),
                number(values, LookupField.FIBRE), number(values, LookupField.PROTEIN),
                number(values, LookupField.SALT)));
    }

    private static @Nullable BigDecimal number(Map<LookupField, String> values, LookupField field) {
        return ServiceTexts.number(values.get(field));
    }
}
