package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.PropertiesMessageResolver;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-K-2, FM-K-4, Q-I18N-7: the shipped key types and keys exactly as the specification lists them. */
class ShippedKeyTypeTest {

    private final MessageResolver messages = new PropertiesMessageResolver();

    /** FM-K-2 and FM-K-4 literally (German original): key type → its keys in order. */
    private static final Map<ShippedKeyType, List<String>> GERMAN = germanNames();

    private static Map<ShippedKeyType, List<String>> germanNames() {
        Map<ShippedKeyType, List<String>> names = new LinkedHashMap<>();
        names.put(ShippedKeyType.PURCHASE_KIND,
                List.of("Einkaufsart", "Wocheneinkauf", "Einzelkauf", "Geschenk", "Anfangsbestand"));
        names.put(ShippedKeyType.CONSUMPTION_REASON,
                List.of("Verbrauchsgrund", "Kochen", "Snack", "verschenkt", "Sonstiges"));
        names.put(ShippedKeyType.SPOILAGE_REASON,
                List.of("Verderbgrund", "abgelaufen", "Schimmel", "heruntergefallen", "schmeckt nicht", "Sonstiges"));
        names.put(ShippedKeyType.INVENTORY_REASON,
                List.of("Inventurgrund", "Zählkorrektur", "Schwund", "Fund", "Anfangsbestand"));
        names.put(ShippedKeyType.TRANSFER_REASON, List.of("Umlagerungsgrund"));
        names.put(ShippedKeyType.STATE_CHANGE_REASON, List.of("Zustandsgrund"));
        names.put(ShippedKeyType.REVERSAL_REASON,
                List.of("Stornogrund", "Fehleingabe", "doppelt gebucht", "Sonstiges"));
        names.put(ShippedKeyType.PRODUCT_TAGS, List.of("Kennzeichen", "Grundvorrat", "Notvorrat", "Bio"));
        return names;
    }

    private static final Map<ShippedKeyType, List<String>> ENGLISH = Map.of(
            ShippedKeyType.PURCHASE_KIND,
            List.of("Purchase kind", "Weekly shopping", "Single purchase", "Gift", "Initial stock"),
            ShippedKeyType.CONSUMPTION_REASON, List.of("Consumption reason", "Cooking", "Snack", "Given away", "Other"),
            ShippedKeyType.SPOILAGE_REASON,
            List.of("Spoilage reason", "Expired", "Mould", "Dropped", "Tastes bad", "Other"),
            ShippedKeyType.INVENTORY_REASON,
            List.of("Stocktaking reason", "Count correction", "Shrinkage", "Found", "Initial stock"),
            ShippedKeyType.TRANSFER_REASON, List.of("Transfer reason"),
            ShippedKeyType.STATE_CHANGE_REASON, List.of("State change reason"),
            ShippedKeyType.REVERSAL_REASON, List.of("Reversal reason", "Wrong entry", "Booked twice", "Other"),
            ShippedKeyType.PRODUCT_TAGS, List.of("Tags", "Basic supply", "Emergency supply", "Organic"));

    @Test // FM-K-2, FM-K-4, Q-I18N-7: German names exactly as in the specification, in its order
    void germanNames_areThoseOfTheSpecification() {
        assertThat(ShippedKeyType.values()).containsExactlyElementsOf(GERMAN.keySet());
        GERMAN.forEach((type, names) -> assertThat(names(type, Locale.GERMAN)).as(type.name()).isEqualTo(names));
    }

    @Test // Q-I18N-7: English names
    void englishNames() {
        ENGLISH.forEach((type, names) -> assertThat(names(type, Locale.ENGLISH)).as(type.name()).isEqualTo(names));
    }

    @Test // FM-K-2: the booking types of each shipped key type; PRODUCE has none
    void bookingTypes_areThoseOfTheSpecification() {
        Map<ShippedKeyType, Set<BookingType>> expected = new EnumMap<>(ShippedKeyType.class);
        expected.put(ShippedKeyType.PURCHASE_KIND, EnumSet.of(BookingType.PURCHASE));
        expected.put(ShippedKeyType.CONSUMPTION_REASON, EnumSet.of(BookingType.CONSUME));
        expected.put(ShippedKeyType.SPOILAGE_REASON, EnumSet.of(BookingType.SPOIL));
        expected.put(ShippedKeyType.INVENTORY_REASON, EnumSet.of(BookingType.INVENTORY));
        expected.put(ShippedKeyType.TRANSFER_REASON, EnumSet.of(BookingType.TRANSFER, BookingType.SPLIT,
                BookingType.MERGE, BookingType.OPEN));
        expected.put(ShippedKeyType.STATE_CHANGE_REASON, EnumSet.of(BookingType.STATE_CHANGE));
        expected.put(ShippedKeyType.REVERSAL_REASON, EnumSet.of(BookingType.REVERSAL));
        expected.put(ShippedKeyType.PRODUCT_TAGS, EnumSet.noneOf(BookingType.class));

        expected.forEach((type, bookingTypes) -> assertThat(type.bookingTypes()).as(type.name())
                .isEqualTo(bookingTypes));
        assertThat(Arrays.stream(ShippedKeyType.values()).flatMap(type -> type.bookingTypes().stream()))
                .doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(EnumSet.complementOf(EnumSet.of(BookingType.PRODUCE)));
    }

    @Test // FM-K-2 (spoilage and stocktaking required), FM-K-4 (product tags: usage PRODUCT, deletable)
    void requiredSystemAndUsage() {
        assertThat(Arrays.stream(ShippedKeyType.values()).filter(ShippedKeyType::required))
                .containsExactly(ShippedKeyType.SPOILAGE_REASON, ShippedKeyType.INVENTORY_REASON);
        assertThat(Arrays.stream(ShippedKeyType.values()).filter(type -> !type.system()))
                .containsExactly(ShippedKeyType.PRODUCT_TAGS);
        assertThat(Arrays.stream(ShippedKeyType.values()).filter(type -> type.usage() == KeyUsage.PRODUCT))
                .containsExactly(ShippedKeyType.PRODUCT_TAGS);
        assertThat(Arrays.stream(ShippedKeyType.values()).flatMap(type -> type.keys().stream()))
                .allSatisfy(key -> assertThat(key.color()).matches(BookingKey.COLOR_PATTERN).isUpperCase());
    }

    @Test // FM-K-2, FM-P-6: every shipped key is named <key type>_<code>, its code is unique within its key type
    void shippedKeys_areNamedAfterTheirKeyTypeAndCode() {
        assertThat(ShippedKey.values()).allSatisfy(key -> {
            assertThat(key.name()).isEqualTo(key.keyType().name() + "_" + key.code());
            assertThat(key.code().length()).isLessThanOrEqualTo(BookingKey.SHIPPED_KEY_LENGTH);
        });
        assertThat(Arrays.stream(ShippedKeyType.values()).flatMap(type -> type.keys().stream()))
                .containsExactly(ShippedKey.values());
        assertThat(ShippedKey.PURCHASE_KIND_INITIAL_STOCK.code()).isEqualTo(ShippedKey.INVENTORY_REASON_INITIAL_STOCK
                .code());
    }

    @ParameterizedTest // Q-I18N: labels of every booking type and usage in English and German
    @ValueSource(strings = {"en", "de"})
    void enumLabels_exist(String language) {
        Locale locale = Locale.forLanguageTag(language);
        Stream<String> keys = Stream.concat(
                Arrays.stream(BookingType.values()).map(value -> "common.enum.BookingType." + value.name()),
                Arrays.stream(KeyUsage.values()).map(value -> "common.enum.KeyUsage." + value.name()));
        assertThat(keys).allSatisfy(key -> assertThat(messages.resolve(key, locale)).as(key).isNotEqualTo(key));
    }

    private List<String> names(ShippedKeyType type, Locale locale) {
        return Stream.concat(Stream.of(messages.resolve(type.textKey(), locale)),
                type.keys().stream().map(key -> messages.resolve(key.textKey(), locale))).toList();
    }
}
