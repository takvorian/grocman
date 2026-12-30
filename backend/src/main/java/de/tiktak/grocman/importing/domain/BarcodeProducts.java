package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.masterdata.domain.CandidateConversion;
import de.tiktak.grocman.masterdata.domain.PackageUnits;
import de.tiktak.grocman.masterdata.domain.PackageUnits.UnitOfKind;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ResolutionLevel;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import de.tiktak.grocman.masterdata.domain.UnitDraft;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * The products the barcodes belong to, as they are after the stage before: saved in a run, planned in a preview. Knows
 * what one package of a product holds without its barcodes (FM-P-4, D40).
 */
final class BarcodeProducts {

    /** Of a unit whose kind is an open question of a preview: what is proposed there. */
    private static final UnitKind PROPOSED_KIND = UnitKind.PACKAGE;

    private final ImportedBasics basics;
    private final ImportedProducts imported;
    private final boolean preview;
    private final Map<Long, StoredProduct> stored;
    private final Map<Long, ProductTarget> byId = new HashMap<>();

    BarcodeProducts(StageHandover handover, Collection<StoredProduct> products) {
        this.basics = handover.basics();
        this.imported = Objects.requireNonNull(handover.products(), "the products come first");
        this.preview = handover.isPreview();
        this.stored = products.stream().collect(Collectors.toMap(StoredProduct::id, Function.identity()));
        imported.plan().targets().forEach(target -> byId.put(target.id(), target));
    }

    /** {@code null} when GrocMan does not have the product after the import. */
    @Nullable ProductTarget target(long grocyId) {
        ProductTarget target = imported.plan().target(grocyId);
        return target == null || after(target) == null ? null : target;
    }

    private @Nullable ProductDraft after(ProductTarget target) {
        StoredProduct now = stored.get(target.id());
        return preview ? imported.plan().after(target) : now == null ? null : now.draft();
    }

    String nameOf(long id) {
        ProductTarget target = byId.get(id);
        return target != null ? target.name()
                : Objects.requireNonNull(stored.get(id), "it has a barcode").draft().name();
    }

    /** The version a product was read with, by its id. */
    Map<Long, Long> versions(Collection<ProductTarget> targets) {
        return targets.stream().map(target -> Objects.requireNonNull(stored.get(target.id()), "saved before"))
                .distinct().collect(Collectors.toMap(StoredProduct::id, StoredProduct::version));
    }

    /** The unit that stands for one package of the product; {@code null}: none does. */
    @Nullable UnitOfKind packageUnit(ProductTarget target) {
        Long purchase = links(target).purchaseUnitId();
        return PackageUnits.packageUnit(purchase == null ? null : unit(purchase), unit(stockUnitId(target)));
    }

    private ProductLinks links(ProductTarget target) {
        return Objects.requireNonNull(after(target), "GrocMan has it").links();
    }

    long stockUnitId(ProductTarget target) {
        return Objects.requireNonNull(links(target).stockUnitId(), "required");
    }

    private UnitOfKind unit(long id) {
        UnitDraft draft = basics.units().draftOf(id);
        return new UnitOfKind(id, draft == null ? PROPOSED_KIND : draft.kind());
    }

    /** The conversions of the product, its parent product and the global ones: all but those of barcodes. */
    List<CandidateConversion> conversions(ProductTarget target) {
        Long parent = links(target).parentProductId();
        List<CandidateConversion> candidates = new ArrayList<>();
        add(candidates, imported.conversions().of(target.id(), target), ResolutionLevel.PRODUCT);
        if (parent != null) {
            add(candidates, imported.conversions().of(parent, byId.get(parent)), ResolutionLevel.PARENT_PRODUCT);
        }
        add(candidates, basics.conversions().after(), ResolutionLevel.GLOBAL);
        return candidates;
    }

    /** The numbers of the conversions decide nothing: a level has one for a pair of units at most. */
    private void add(List<CandidateConversion> candidates, List<ConversionPlan.Conversion> conversions,
            ResolutionLevel level) {
        conversions.forEach(conversion -> candidates.add(new CandidateConversion(candidates.size(), conversion.from(),
                conversion.to(), conversion.factor(), level, unit(conversion.from()).kind().isMeasure()
                        && unit(conversion.to()).kind().isMeasure())));
    }
}
