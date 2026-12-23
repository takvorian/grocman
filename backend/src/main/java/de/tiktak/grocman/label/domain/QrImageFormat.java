package de.tiktak.grocman.label.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** File formats of a single QR code (FM-QR-1); in query parameters in lower case ({@code format=svg}). */
public enum QrImageFormat {
    SVG,
    PNG;

    /** The format written as in a query parameter; empty for anything else. */
    public static Optional<QrImageFormat> fromParameter(String value) {
        return Arrays.stream(values()).filter(format -> format.name().toLowerCase(Locale.ROOT).equals(value))
                .findFirst();
    }
}
