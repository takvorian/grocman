package de.tiktak.grocman.masterdata.domain;

/** The master records of this module that other records use (FM-L, FM-ST). */
public enum RecordKind {
    LOCATION,
    STORE,
    PRODUCT_GROUP,
    STATE,
    ACTION
}
