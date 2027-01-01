package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.StoredProduct;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    record Parent(long id, boolean active) {

        private static Parent of(ProductTarget target) {
            return new Parent(target.id(), target.isActive());
        }
    }

    /**
     * A message whose last argument is what a parent is called in GrocMan after the import: known only once everything
     * is saved, because the rules can refuse its new name.
     *
     * @param first the argument before it
     * @param parentId below 0 for one the import creates
     */
    record Saying(ImportMessageCode code, ImportArgument first, long parentId) {
    }

    private final ProductAssignment products;
    private final StageReport report;
    /** Products of GrocMan with children that keep them. */
    private final Set<Long> parentsOfUnchanged;
    private final Map<ProductTarget, List<Saying>> sayings = new HashMap<>();

    ProductParents(ProductAssignment products, StageReport report) {
        this.products = products;
        this.report = report;
        this.parentsOfUnchanged = products.unchangedProducts().stream()
                .map(product -> product.draft().links().parentProductId()).filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    /**
     * What is above a product.
     *
     * @param target {@code null}: a product of GrocMan that the import does not change
     */
    private record Above(@Nullable ProductTarget target, @Nullable StoredProduct unchanged) {

        private static Above of(ProductTarget target) {
            return new Above(target.follows() ? target : null, target.stored());
        }

        /** As Grocy calls it, unless its row there cannot be taken over. */
        private String nameInGrocy(ProductAssignment products) {
            ProductTarget known = target != null ? target : products.withId(id());
            return known != null ? known.record().name()
                    : Objects.requireNonNull(unchanged, "one of both").draft().name();
        }

        private long id() {
            return target != null ? target.id() : Objects.requireNonNull(unchanged, "one of both").id();
        }
    }

    /** What is still to be said about a product. */
    List<Saying> sayings(ProductTarget target) {
        return sayings.getOrDefault(target, List.of());
    }

    /** @param target one that follows Grocy, after every product has got its name */
    @Nullable Parent parentOf(ProductTarget target) {
        long number = target.record().row().reference(PARENT).orElse(0);
        Above direct = above(target);
        if (direct == null) {
            if (number != 0) {
                report.say(target.ref(), ImportMessageCode.PARENT_MISSING, ImportArgument.number(number));
            }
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
            sayings.computeIfAbsent(target, any -> new ArrayList<>()).add(new Saying(
                    ImportMessageCode.PARENT_FLATTENED, ImportArgument.text(direct.nameInGrocy(products)), top.id()));
        }
        if (!top.active() && !isPresentParent(target, top)) {
            sayings.computeIfAbsent(target, any -> new ArrayList<>()).add(new Saying(
                    ImportMessageCode.REFERENCE_INACTIVE, ProductField.PARENT.label(), top.id()));
            return null;
        }
        return top;
    }

    private static boolean isPresentParent(ProductTarget target, Parent parent) {
        return Objects.equals(presentParent(target), parent.id());
    }

    private static @Nullable Long presentParent(ProductTarget target) {
        StoredProduct stored = target.stored();
        return stored == null ? null : stored.draft().links().parentProductId();
    }

    /**
     * The parent Grocy names. One whose row cannot be taken over this time is the product it became before, whatever
     * the reason; {@code null} when Grocy names none, or one that neither Grocy nor GrocMan has.
     */
    private @Nullable Above above(ProductTarget target) {
        GrocyRow row = target.record().row();
        if (row.isUnreadableReference(PARENT)) {
            Long present = presentParent(target);
            return present == null ? null : withId(present);
        }
        long number = row.reference(PARENT).orElse(0);
        ProductTarget named = products.target(number);
        if (named != null) {
            return named.isThere() ? Above.of(named) : null;
        }
        StoredProduct leftOut = products.ofLeftOutRow(number);
        return leftOut == null ? null : new Above(null, leftOut);
    }

    private Above withId(long id) {
        ProductTarget known = products.withId(id);
        return known != null ? Above.of(known) : new Above(null,
                Objects.requireNonNull(products.stored().get(id), "referenced by a foreign key"));
    }

    /** {@code null} when the way up leads back to the product itself. */
    private @Nullable Parent topmost(ProductTarget target, Above direct) {
        List<ProductTarget> passed = new ArrayList<>();
        Above current = direct;
        while (true) {
            ProductTarget following = current.target();
            if (following == null) {
                return ofUnchanged(Objects.requireNonNull(current.unchanged(), "one of both"));
            }
            if (following == target) {
                return null;
            }
            if (passed.contains(following)) {
                return Parent.of(following); // a circle this product hangs on: its members have no parent
            }
            passed.add(following);
            Above next = parentsOfUnchanged.contains(following.id()) ? null : above(following);
            if (next == null) {
                return Parent.of(following);
            }
            current = next;
        }
    }

    private Parent ofUnchanged(StoredProduct unchanged) {
        Long parentId = unchanged.draft().links().parentProductId();
        StoredProduct top = parentId == null ? unchanged
                : Objects.requireNonNull(products.stored().get(parentId), "referenced by a foreign key");
        ProductTarget known = products.withId(top.id());
        return known != null ? Parent.of(known) : new Parent(top.id(), top.draft().active());
    }
}
