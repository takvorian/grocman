package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/** One step of a calculation path as arithmetic: multiply by the factor, or divide by it when {@link #inverse}. */
interface PathStep {

    BigDecimal factor();

    boolean inverse();
}
