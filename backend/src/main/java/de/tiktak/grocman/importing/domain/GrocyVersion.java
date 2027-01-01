package de.tiktak.grocman.importing.domain;

import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A version of Grocy such as {@code 4.8.0}. */
record GrocyVersion(int major, int minor, int patch) implements Comparable<GrocyVersion> {

    /** Older ones send numbers as texts. */
    static final GrocyVersion OLDEST = new GrocyVersion(4, 0, 0);
    /** The one the answers in the tests were recorded with; newer ones are read, with a hint. */
    static final GrocyVersion NEWEST_TESTED = new GrocyVersion(4, 8, 0);

    private static final Pattern FORM = Pattern.compile("v?(\\d{1,6})\\.(\\d{1,6})(?:\\.(\\d{1,6}))?(?:[-+].*)?");
    private static final Comparator<GrocyVersion> ORDER = Comparator.comparingInt(GrocyVersion::major)
            .thenComparingInt(GrocyVersion::minor).thenComparingInt(GrocyVersion::patch);
    private static final int PATCH_GROUP = 3;

    static Optional<GrocyVersion> parse(String text) {
        Matcher matcher = FORM.matcher(text.strip());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String patch = matcher.group(PATCH_GROUP);
        return Optional.of(new GrocyVersion(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                patch == null ? 0 : Integer.parseInt(patch)));
    }

    boolean isSupported() {
        return compareTo(OLDEST) >= 0;
    }

    boolean isNewerThanTested() {
        return compareTo(NEWEST_TESTED) > 0;
    }

    @Override
    public int compareTo(GrocyVersion other) {
        return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
