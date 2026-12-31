package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-1: gives every product a name of its own. Of those that are called alike the one with the lowest number in
 * Grocy keeps the name, the others get the first free {@code " (2)"}, {@code " (3)"}…; one that has such a name keeps
 * it, so that the next import changes nothing.
 */
final class ProductNumbering {

    private static final int FIRST_NUMBER = 2;
    private static final Pattern NUMBER = Pattern.compile("[2-9]|[1-9][0-9]{1,8}");

    private final StageReport report;
    /** Who has a name after the import; {@code null}: a product Grocy does not know or that is not changed. */
    private final Map<String, @Nullable ProductTarget> holders = new HashMap<>();

    ProductNumbering(List<StoredProduct> unchanged, StageReport report) {
        this.report = report;
        unchanged.forEach(product -> holders.put(UniqueNames.comparisonKey(product.draft().name()), null));
    }

    /** @param targets those that follow Grocy, by their numbers there */
    void giveNames(List<ProductTarget> targets) {
        List<ProductTarget> without = new ArrayList<>();
        for (ProductTarget target : targets) {
            if (isGiven(target.record().name(), target)) {
                target.named(target.record().name());
            } else {
                without.add(target);
            }
        }
        List<ProductTarget> withoutNumber = without.stream().filter(target -> !keepsItsNumber(target)).toList();
        withoutNumber.forEach(this::number);
        without.forEach(this::say);
    }

    private boolean isGiven(String name, ProductTarget target) {
        String key = UniqueNames.comparisonKey(name);
        if (holders.containsKey(key)) {
            return false;
        }
        holders.put(key, target);
        return true;
    }

    private boolean keepsItsNumber(ProductTarget target) {
        StoredProduct stored = target.stored();
        if (stored == null) {
            return false;
        }
        String name = stored.draft().name();
        int number = name.lastIndexOf(" (") + 2;
        String digits = number > 1 && name.endsWith(")") ? name.substring(number, name.length() - 1) : "";
        return NUMBER.matcher(digits).matches()
                && name.equals(numbered(target.record().name(), Integer.parseInt(digits)))
                && isGiven(name, target);
    }

    private void number(ProductTarget target) {
        for (int number = FIRST_NUMBER;; number++) {
            String name = numbered(target.record().name(), number);
            if (isGiven(name, target)) {
                target.named(name);
                return;
            }
        }
    }

    /** The name with the number, cut before it where both together are too long. */
    private static String numbered(String name, int number) {
        String suffix = " (" + number + ")";
        int length = Math.min(name.length(), NamedRecord.NAME_MAX_LENGTH - suffix.length());
        while (true) {
            String numbered = UniqueNames.displayName(LogText.cut(name, length)) + suffix;
            if (UniqueNames.comparisonKey(numbered).length() <= UniqueNames.KEY_MAX_LENGTH) {
                return numbered;
            }
            length--;
        }
    }

    private void say(ProductTarget target) {
        ProductTarget holder = holders.get(target.record().key());
        ImportArgument name = ImportArgument.text(target.record().name());
        if (holder == null) {
            report.say(target.ref(), ImportMessageCode.NAME_NUMBERED_BESIDE_OTHER, name,
                    ImportArgument.text(target.name()));
        } else {
            // as Grocy calls it: the rules can still refuse that GrocMan calls it so
            report.say(target.ref(), ImportMessageCode.NAME_NUMBERED, ImportArgument.text(holder.record().name()),
                    ImportArgument.text(holder.ref().externalId()), ImportArgument.text(target.name()));
        }
    }
}
