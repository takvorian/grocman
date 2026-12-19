package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.text.PropertiesFormat;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** File formats of export and import (W25.4); in query parameters in lower case ({@code format=json}). */
public enum TransferFormat {
    /** {@code key=text} lines, UTF-8 ({@link PropertiesFormat}). */
    PROPERTIES,
    /** One flat JSON object {@code {"key": "text"}}, UTF-8. */
    JSON;

    /** The value in query parameters. */
    public String parameterValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The format written as in a query parameter; empty for anything else. */
    public static Optional<TransferFormat> fromParameter(String value) {
        return Arrays.stream(values()).filter(format -> format.parameterValue().equals(value)).findFirst();
    }
}
