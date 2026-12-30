package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.StoredProduct;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * FM-P-2: Grocy allows parents of parents, GrocMan one level. A product becomes the child of the topmost one above it;
 * products that are above each other in a circle have no parent. What the import does not change keeps the parent and
 * the children it has in GrocMan.
 */
final class ProductParents {

    static final String PARENT = "parent_product_id";

    /** The parent of a product; the id is below 0 when the import creates it. */
    record Parent(long id, String name, boolean active) {

        private static Parent of(ProductTarget target) {
            return new Parent(target.id(), target.name(), target.isActive());
        }
    }

    private final ProductAssignment products;
    private final StageReport report;
    /** Products of GrocMan with children that keep them. */
    private final Set<Long> parentsOfUnchanged;

    ProductParents(ProductAssignment products, StageReport report) {
        this.products = products;
        this.report = report;
        this.parentsOfUnchanged = products.unchangedProducts().stream()
                .map(product -> product.draft().links().parentProductId()).filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    /** @param target one that follows Grocy, after every product has got its name */
    @Nullable Parent parentOf(ProductTarget target) {
        long number = target.record().row().reference(PARENT).orElse(0);
        if (number == 0) {
            return null;
        }
        ProductTarget direct = products.target(number);
        if (direct == null || !direct.isThere()) {
            report.say(target.ref(), ImportMessageCode.PARENT_MISSING, ImportArgument.number(number));
            return null;
        }
        if (parentsOfUnchanged.contains(target.id())) {
            report.say(target.ref(), ImportMessageCode.PARENT_HAS_CHILDREN);
            return null;
        }
        Parent top = topmost(target, direct);
        if (top == null) {
            report.say(target.ref(), ImportMessageCode.PARENT_CIRCLE);
            return null;
        }
        if (top.id() != direct.id()) {
            report.say(target.ref(), ImportMessageCode.PARENT_FLATTENED, ImportArgument.text(direct.name()),
                    ImportArgument.text(top.name()));
        }
        if (!top.active() && !isPresentParent(target, top)) {
            report.say(target.ref(), ImportMessageCode.REFERENCE_INACTIVE, ProductField.PARENT.label(),
                    ImportArgument.text(top.name()));
            return null;
        }
        return top;
    }

    private static boolean isPresentParent(ProductTarget target, Parent parent) {
        StoredProduct stored = target.stored();
        return stored != null && Objects.equals(stored.draft().links().parentProductId(), parent.id());
    }

    /** {@code null} when the way up leads back to the product itself. */
    private @Nullable Parent topmost(ProductTarget target, ProductTarget direct) {
        List<ProductTarget> above = new ArrayList<>();
        ProductTarget current = direct;
        while (true) {
            if (current == target) {
                return null;
            }
            if (above.contains(current)) {
                return Parent.of(current); // a circle this product hangs on: its members have no parent
            }
            above.add(current);
            if (!current.follows()) {
                return ofUnchanged(current);
            }
            ProductTarget next = parentsOfUnchanged.contains(current.id()) ? null
                    : products.target(current.record().row().reference(PARENT).orElse(0));
            if (next == null || !next.isThere()) {
                return Parent.of(current);
            }
            current = next;
        }
    }

    private Parent ofUnchanged(ProductTarget unchanged) {
        StoredProduct stored = Objects.requireNonNull(unchanged.stored(), "only stored ones are not changed");
        Long parentId = stored.draft().links().parentProductId();
        if (parentId == null) {
            return Parent.of(unchanged);
        }
        ProductTarget known = products.withId(parentId);
        if (known != null) {
            return Parent.of(known);
        }
        StoredProduct parent = Objects.requireNonNull(products.stored().get(parentId), "referenced by a foreign key");
        return new Parent(parentId, parent.draft().name(), parent.draft().active());
    }
}
