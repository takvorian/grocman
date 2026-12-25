package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Elsewhere;
import de.tiktak.grocman.barcode.domain.LookupOutcome.Failed;
import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.barcode.domain.LookupOutcome.NotFound;
import de.tiktak.grocman.barcode.domain.ServiceRequests.JsonAnswer;
import de.tiktak.grocman.common.text.MessageResolver;
import java.math.RoundingMode;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;

/**
 * One database of the Open Food Facts family (FM-BC-5, D33, D34). All four are this class.
 *
 * <p>The version of the interface is part of the address: without it the server answers in whatever form is newest. A
 * barcode that another database of the family has is answered with 404 and the name of that database, so one request,
 * at most two, search all four.
 */
public class OpenFactsProvider implements BarcodeLookupProvider {

    static final String FAMILY = "openFacts";
    /** Per minute and internet address; whether per database or for all together is not documented, so: together. */
    static final int REQUESTS_PER_MINUTE = 15;
    static final Licence DATA_LICENCE = new Licence("ODbL 1.0", "https://opendatacommons.org/licenses/odbl/1-0/");
    static final Licence PICTURE_LICENCE = new Licence("CC BY-SA 3.0",
            "https://creativecommons.org/licenses/by-sa/3.0/");
    private static final String API = "/api/v3.6/product/";
    private static final String PRODUCT_NOT_FOUND = "product_not_found";
    private static final String OTHER_PRODUCT_TYPE = "product_found_with_a_different_product_type";
    private static final String MILLILITRE = "ml";
    /** Of the calculated content: with three decimal places {@link ContentText} could take it for thousands. */
    private static final int CONTENT_SCALE = 2;
    /** A category without translation starts with the code of its language: {@code en:Sodas}. */
    private static final Pattern UNTRANSLATED = Pattern.compile("[a-z]{2,3}:.*");

    private final OpenFactsDatabase database;
    private final ServiceRequests requests;
    private final MessageResolver languages;

    public OpenFactsProvider(OpenFactsDatabase database, ServiceRequests requests, MessageResolver languages) {
        this.database = database;
        this.requests = requests;
        this.languages = languages;
    }

    @Override
    public String identifier() {
        return database.identifier();
    }

    @Override
    public String displayName() {
        return database.displayName();
    }

    @Override
    public String family() {
        return FAMILY;
    }

    @Override
    public int requestsPerMinute() {
        return REQUESTS_PER_MINUTE;
    }

    @Override
    public Licence dataLicence() {
        return DATA_LICENCE;
    }

    @Override
    public Licence pictureLicence() {
        return PICTURE_LICENCE;
    }

    @Override
    public Set<String> pictureHosts() {
        return Set.of(database.pictureHost());
    }

    @Override
    public ProviderAnswer lookup(String barcode, ProviderAccess access) {
        String language = languages.defaultLocale().getLanguage();
        return requests.ask(address(barcode, language), Map.of(), NetworkScope.PUBLIC, access,
                answer -> outcome(answer, barcode, language));
    }

    /** Only the used fields, in the default language of the installation: the cache serves all users. */
    private URI address(String barcode, String language) {
        List<String> fields = List.of("code", "product_name", "product_name_" + language, "generic_name",
                "generic_name_" + language, "brands", "quantity", "product_quantity", "product_quantity_unit",
                "categories_tags_" + language, "image_front_url", "nutrition", "nutriments");
        return URI.create(database.webAddress() + API + barcode + "?fields=" + String.join(",", fields) + "&lc="
                + language);
    }

    private LookupOutcome outcome(JsonAnswer answer, String barcode, String language) {
        JsonNode product = answer.root().path("product");
        if (answer.status() != ServiceRequests.NOT_FOUND) {
            return product.isObject() ? found(product, barcode, language) : new Failed(LookupFailure.NOT_READABLE);
        }
        return switch (answer.root().path("result").path("id").asString("")) {
            case PRODUCT_NOT_FOUND -> new NotFound();
            case OTHER_PRODUCT_TYPE -> elsewhere(answer.root());
            default -> new Failed(LookupFailure.NOT_READABLE);
        };
    }

    private static LookupOutcome elsewhere(JsonNode root) {
        String productType = root.path("errors").path(0).path("field").path("value").asString("");
        return OpenFactsDatabase.ofProductType(productType)
                .<LookupOutcome>map(other -> new Elsewhere(other.identifier())).orElseGet(NotFound::new);
    }

    private LookupOutcome found(JsonNode product, String barcode, String language) {
        Optional<String> name = Stream.of("product_name_" + language, "product_name", "generic_name_" + language,
                "generic_name").flatMap(field -> text(product, field, ServiceProduct.NAME_MAX_LENGTH).stream())
                .findFirst();
        if (name.isEmpty()) {
            return new NotFound();
        }
        boolean inMillilitres = product.path("product_quantity_unit").asString("").equals(MILLILITRE);
        return new Found(new ServiceProduct(name.get(),
                text(product, "brands", ServiceProduct.TEXT_MAX_LENGTH).orElse(null),
                content(product).orElse(null), categories(product.path("categories_tags_" + language)),
                database.hasNutrition() ? OpenFactsNutrition.read(product, inMillilitres).orElse(null) : null,
                ServiceTexts.webAddress(product.path("image_front_url").asString("")).orElse(null),
                database.webAddress() + "/product/" + product.path("code").asString(barcode).replaceAll("\\D", "")));
    }

    /**
     * The text of the package. What the service calculated from it in g or ml can be wrong ({@code 100 g x 4} became
     * 100), so it counts only when there is no text, and never when it is 0, which the service writes too.
     */
    private static Optional<String> content(JsonNode product) {
        return text(product, "quantity", ServiceProduct.TEXT_MAX_LENGTH).or(() -> calculatedContent(product));
    }

    private static Optional<String> calculatedContent(JsonNode product) {
        Optional<String> unit = text(product, "product_quantity_unit", ServiceProduct.TEXT_MAX_LENGTH);
        return Optional.ofNullable(ServiceTexts.number(product.path("product_quantity").asString("")))
                .map(amount -> amount.setScale(CONTENT_SCALE, RoundingMode.HALF_UP))
                .filter(amount -> amount.signum() > 0)
                .flatMap(amount -> unit.map(known -> amount.stripTrailingZeros().toPlainString() + " " + known));
    }

    private static List<String> categories(JsonNode tags) {
        List<String> fromSpecific = new ArrayList<>();
        for (JsonNode tag : tags) {
            ServiceTexts.line(tag.asString(""), ServiceProduct.TEXT_MAX_LENGTH)
                    .filter(category -> !UNTRANSLATED.matcher(category).matches()).ifPresent(fromSpecific::addFirst);
        }
        return fromSpecific.stream().limit(ServiceProduct.MOST_CATEGORIES).toList();
    }

    private static Optional<String> text(JsonNode product, String field, int maxLength) {
        JsonNode value = product.path(field);
        return value.isValueNode() ? ServiceTexts.line(value.asString(""), maxLength) : Optional.empty();
    }
}
