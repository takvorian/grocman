package de.tiktak.grocman.common.validation;

import java.io.Serializable;

/**
 * Dynamic payload of a violation of a constraint that judges several properties at once: the field code it reports
 * instead of the one derived from the name of its annotation, because it stands for several rules with codes of their
 * own.
 */
public record FieldCode(String code) implements Serializable {
}
