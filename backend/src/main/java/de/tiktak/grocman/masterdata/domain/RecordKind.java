package de.tiktak.grocman.masterdata.domain;

/** The master records of this module that other records use (FM-U, FM-CT, FM-L, FM-ST, FM-P). */
public enum RecordKind {
    UNIT,
    CONTAINER_TYPE,
    LOCATION,
    STORE,
    PRODUCT_GROUP,
    STATE,
    ACTION,
    PRODUCT
}
