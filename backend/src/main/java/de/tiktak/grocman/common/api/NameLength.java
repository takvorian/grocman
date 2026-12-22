package de.tiktak.grocman.common.api;

/** M1-B0 (2): what {@code maxLength} of a name property cannot say in the contract. */
public final class NameLength {

    /**
     * Description of every name property with a {@code maxLength}: OpenAPI counts code points, the server
     * ({@link de.tiktak.grocman.common.text.UniqueNames}) UTF-16 code units and, for unique names, their longer
     * comparison key.
     */
    public static final String RULE = "The server counts UTF-16 code units (an emoji counts as two or more), not code "
            + "points as maxLength does, so it may refuse a name within maxLength as too long (NAME_TOO_LONG).";

    private NameLength() {
    }
}
