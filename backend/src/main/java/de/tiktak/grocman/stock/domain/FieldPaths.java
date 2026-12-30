package de.tiktak.grocman.stock.domain;

/** How the fields of the lines of a booking request are named in its field errors (API-C-5). */
public final class FieldPaths {

    private FieldPaths() {
    }

    /** What stands before the fields of a line, e.g. {@code lines[2].}. */
    public static String line(int index) {
        return element("lines", index);
    }

    /** Likewise for another list of a request. */
    static String element(String list, int index) {
        return item(list, index) + ".";
    }

    /** An element that has no fields of its own, e.g. {@code leaveEmpty[0]}. */
    static String item(String list, int index) {
        return list + "[" + index + "]";
    }
}
