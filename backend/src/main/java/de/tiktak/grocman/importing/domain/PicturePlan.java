package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.ProductPicture;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Decides which pictures of products are fetched from Grocy (FM-IMP-3, FM-P-9): only for products an import created,
 * and never in place of what the user has done to a picture since. Nothing is fetched to decide it.
 */
final class PicturePlan {

    static final String FILE_NAME = "picture_file_name";
    private static final ImportEntity ENTITY = ImportEntity.PICTURE;

    private final ProductSync products;
    private final StageContext context;
    private final StageReport report;
    private final PictureTransfer transfer;
    private final KnownOrigins knownProducts;
    private final KnownOrigins knownPictures;

    PicturePlan(ProductSync products, ImportMappings mappings, StageContext context, PictureTransfer transfer) {
        this.products = products;
        this.context = context;
        this.report = context.report();
        this.transfer = transfer;
        this.knownProducts = mappings.of(ImportSource.GROCY, ImportEntity.PRODUCT);
        this.knownPictures = mappings.of(ImportSource.GROCY, ENTITY);
    }

    /**
     * The product of GrocMan a picture belongs to.
     *
     * @param picture with an id below 0 for a product the previewed import creates
     */
    private record Owner(ProductPicture picture, boolean ofImport) {
    }

    /** @param rows the products of Grocy */
    List<PlannedChange> plan(List<GrocyRow> rows) {
        List<GrocyRow> withPicture = rows.stream().filter(row -> fileName(row) != null).toList();
        report.read(ENTITY, withPicture.size());
        Map<Long, Owner> owners = owners(rows);
        if (owners.isEmpty()) {
            report.say(ImportMessageCode.PICTURES_WITHOUT_PRODUCTS);
            return withPicture.stream().map(row -> PlannedChange.skipped(ENTITY)).toList();
        }
        sayCount(ImportMessageCode.PICTURES_OF_MISSING_PRODUCTS,
                withPicture.stream().filter(row -> !owners.containsKey(row.id())).count());
        sayCount(ImportMessageCode.PICTURES_OF_OTHER_PRODUCTS, withPicture.stream().map(row -> owners.get(row.id()))
                .filter(Objects::nonNull).filter(owner -> !owner.ofImport()).count());
        List<PlannedChange> changes = new ArrayList<>();
        for (GrocyRow row : withPicture) {
            Owner owner = owners.get(row.id());
            changes.add(owner == null || !owner.ofImport() ? PlannedChange.skipped(ENTITY)
                    : change(row, owner.picture()));
        }
        if (context.handover().isPreview() && !changes.isEmpty()) {
            report.say(ENTITY, ImportMessageCode.PICTURES_CHECKED_LATER);
        }
        return changes;
    }

    private void sayCount(ImportMessageCode code, long number) {
        if (number > 0) {
            report.say(ENTITY, code, ImportArgument.number(number));
        }
    }

    static @Nullable String fileName(GrocyRow row) {
        String name = row.text(FILE_NAME);
        return name == null || name.isBlank() ? null : name;
    }

    // --- Products ---------------------------------------------------------------------------------------------------

    /** By the numbers of the products in Grocy; those GrocMan does not have are missing. */
    private Map<Long, Owner> owners(List<GrocyRow> rows) {
        Map<Long, ProductPicture> stored = products.findPictures().stream()
                .collect(Collectors.toMap(ProductPicture::id, Function.identity()));
        ImportedProducts planned = context.handover().isPreview() ? context.handover().products() : null;
        Function<GrocyRow, @Nullable Owner> owner = planned == null ? row -> imported(row, stored)
                : row -> planned(planned.plan().target(row.id()), stored);
        return rows.stream().filter(row -> owner.apply(row) != null)
                .collect(Collectors.toMap(GrocyRow::id, row -> Objects.requireNonNull(owner.apply(row))));
    }

    private @Nullable Owner imported(GrocyRow row, Map<Long, ProductPicture> stored) {
        ImportMapping mapping = knownProducts.of(SourceRef.of(ImportEntity.PRODUCT, row.id(), ""));
        ProductPicture product = mapping == null ? null : stored.get(mapping.getInternalId());
        return product == null ? null : new Owner(product, knownProducts.isCreatedByImport(product.id()));
    }

    /** In a preview the products of the stage before are not saved. */
    private static @Nullable Owner planned(@Nullable ProductTarget target, Map<Long, ProductPicture> stored) {
        if (target == null || !target.isThere()) {
            return null;
        }
        ProductPicture picture = target.stored() == null ? new ProductPicture(target.id(), 0, target.name(), null)
                : Objects.requireNonNull(stored.get(target.id()), "read in one transaction");
        return new Owner(picture, target.isOfImport());
    }

    // --- Pictures ---------------------------------------------------------------------------------------------------

    /** The picture an import attached is the one with the number it noted then, for the product it noted then. */
    private PlannedChange change(GrocyRow row, ProductPicture product) {
        SourceRef ref = SourceRef.of(ENTITY, row.id(), product.name());
        if (row.holdsKey()) {
            report.say(ref, ImportMessageCode.KEY_IN_TEXT);
            return PlannedChange.skipped(ENTITY);
        }
        ImportMapping mapping = knownPictures.of(ref);
        boolean ofThisProduct = mapping != null && Objects.equals(mapping.getOwnerId(), product.id());
        Long attached = ofThisProduct ? Long.valueOf(mapping.getInternalId()) : null;
        if (!Objects.equals(product.pictureFileId(), attached)) {
            report.say(ref, ImportMessageCode.PICTURE_OF_USER);
            return PlannedChange.skipped(ENTITY);
        }
        String fileName = Objects.requireNonNull(fileName(row), "only those with a picture");
        if (attached != null && ImportMapping.externalNameOf(fileName).equals(mapping.getExternalName())) {
            return PlannedChange.none(ENTITY, Outcome.UNCHANGED);
        }
        if (attached != null && context.behaviour() == ImportBehaviour.SKIP) {
            return PlannedChange.skipped(ENTITY);
        }
        PictureTransfer.Picture picture = new PictureTransfer.Picture(ref, fileName, product.id(), attached,
                mapping == null ? null : mapping.getId());
        transfer.expect();
        Outcome outcome = attached == null ? Outcome.CREATED : Outcome.UPDATED;
        return new PlannedChange(ENTITY, outcome,
                () -> transfer.isDone(picture, report) ? outcome : Outcome.SKIPPED);
    }
}
