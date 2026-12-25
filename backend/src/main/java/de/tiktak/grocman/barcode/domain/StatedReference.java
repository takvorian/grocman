package de.tiktak.grocman.barcode.domain;

/**
 * The amount a service says its nutrition values are for (D34 (e)); label {@code common.enum.StatedReference.<VALUE>}.
 * GrocMan offers the values for 100 ml when the content of the package is a volume, whatever the service says.
 */
public enum StatedReference {
    PER_100_G,
    PER_100_ML
}
