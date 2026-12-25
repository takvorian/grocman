package de.tiktak.grocman.barcode.domain;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Answers of barcode services in {@code src/test/resources/barcode}. The {@code off-…} and {@code obf-…} files are real
 * answers of the Open Food Facts family fetched once (data: ODbL 1.0), except {@code off-incomplete} and
 * {@code off-without-name}, which are written by hand like {@code configured-found}, and
 * {@code off-prepared}: the recorded drink whose set per 100 ml is marked as for the prepared product.
 */
public final class BarcodeFixtures {

    /** Nutrition per 100 g, new form. */
    public static final String FOUND = "4000417025005";
    /** A drink. */
    public static final String DRINK = "5449000000996";
    public static final String NOT_FOUND = "4099512736480";
    /** At Open Food Facts: "is at Open Beauty Facts". */
    public static final String BEAUTY = "4066447341942";
    /** Nutrition in the form before API 3.5. */
    public static final String OLD_NUTRITION = "3017620422003";
    /** Used with the files written by hand. */
    public static final String ANY = "4006381333931";

    private BarcodeFixtures() {
    }

    public static String read(String name) {
        try (InputStream file = BarcodeFixtures.class.getResourceAsStream("/barcode/" + name + ".json")) {
            return new String(file.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
