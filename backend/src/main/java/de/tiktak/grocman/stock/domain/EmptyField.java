package de.tiktak.grocman.stock.domain;

/** The fields of a booking request that get a proposal but can be left empty on purpose (D62, D66). */
public enum EmptyField {
    DUE_DATE,
    CHILL_FROM,
    PURCHASED_ON,
    CONTAINER_TYPE,
    TARE_WEIGHT
}
