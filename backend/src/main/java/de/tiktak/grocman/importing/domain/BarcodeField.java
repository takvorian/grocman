package de.tiktak.grocman.importing.domain;

import java.util.Arrays;
import java.util.Set;

/** What a message about a barcode is about; label {@code server.import.barcodeField.<VALUE>}. */
enum BarcodeField {

    CODE("barcode"),
    CONTENT("amount", "unitId"),
    STORE("storeId"),
    /** Any other one. */
    BARCODE;

    private final Set<String> properties;

    BarcodeField(String... properties) {
        this.properties = Set.of(properties);
    }

    /** @param property as the rules of the barcodes name it */
    static BarcodeField of(String property) {
        return Arrays.stream(values()).filter(field -> field.properties.contains(property)).findFirst()
                .orElse(BARCODE);
    }

    ImportArgument label() {
        return ImportArgument.key("server.import.barcodeField." + name());
    }
}
