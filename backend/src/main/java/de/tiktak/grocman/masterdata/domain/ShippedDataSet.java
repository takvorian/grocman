package de.tiktak.grocman.masterdata.domain;

/** A set of shipped master data that is created once, at the first installation (Q-I18N-7). */
public enum ShippedDataSet {

    /** The shipped units and their global conversions (FM-U-7). */
    UNITS,
    /** The label formats of the label module (FM-QR-5). */
    LABEL_FORMATS
}
