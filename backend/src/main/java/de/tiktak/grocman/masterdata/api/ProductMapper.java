package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.BookedInitialStock;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.CreatedProduct;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.InitialStock;
import de.tiktak.grocman.masterdata.domain.InitialStockType;
import de.tiktak.grocman.masterdata.domain.NutritionDraft;
import de.tiktak.grocman.masterdata.domain.NutritionValues;
import de.tiktak.grocman.masterdata.domain.NutritionView;
import de.tiktak.grocman.masterdata.domain.NutritionWarning;
import de.tiktak.grocman.masterdata.domain.ProductAmounts;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ProductView;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.masterdata.domain.UseCounts;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps product requests and views; absent switches of a new product get {@link ProductBehaviour#DEFAULT} (FM-P-1). */
@Component
public class ProductMapper {

    private static final String NUTRITION_PREFIX = "nutrition.";

    private final UnitMapper units;

    public ProductMapper(UnitMapper units) {
        this.units = units;
    }

    public ProductDraft toDraft(ProductCreateRequest request) {
        ProductBehaviour defaults = ProductBehaviour.DEFAULT;
        return new ProductDraft(request.name(), request.description(), orElse(request.kind(), ProductKind.FOOD),
                request.labelText(), orElse(request.active(), true),
                new ProductLinks(request.productGroupId(), request.parentProductId(), request.stockUnitId(),
                        request.purchaseUnitId(), request.consumeUnitId(), request.defaultContainerTypeId(),
                        request.defaultLocationId(), request.consumeLocationId(), request.defaultStoreId()),
                new ProductBehaviour(orElse(request.stockTracked(), defaults.stockTracked()),
                        orElse(request.checkStockInRecipes(), defaults.checkStockInRecipes()),
                        orElse(request.freezable(), defaults.freezable()),
                        orElse(request.openedCountsAsMissing(), defaults.openedCountsAsMissing()),
                        orElse(request.moveOnOpen(), defaults.moveOnOpen())),
                new ProductAmounts(request.quickConsumeAmount(), request.minStockAmount(), request.tareWeight()),
                new ShelfLife(orElse(request.dueType(), DueType.BEST_BEFORE), orElse(request.neverExpires(), false),
                        request.defaultDueDays(), request.dueDaysAfterOpen(), request.dueDaysAfterFreezing(),
                        request.dueDaysAfterThawing(), orElse(request.chillMode(), ChillMode.NONE),
                        request.chillDays()),
                toDraft(request.nutrition()), orElse(request.keyIds(), List.of()));
    }

    /** @param client value of the header {@link de.tiktak.grocman.common.api.ClientHeader} */
    public @Nullable InitialStock toInitialStock(ProductCreateRequest request, @Nullable String client) {
        List<InitialStockLineRequest> lines = request.initialStock() == null ? List.of() : request.initialStock();
        if (lines.isEmpty() && request.initialStockBooking() == null) {
            return null;
        }
        InitialStockBookingRequest booking = request.initialStockBooking() == null
                ? new InitialStockBookingRequest(null, null, null, null, null) : request.initialStockBooking();
        return new InitialStock(orElse(booking.type(), InitialStockType.INVENTORY), booking.keyId(),
                booking.occurredAt(), booking.note(), client,
                lines.stream().map(ProductMapper::toLine).toList(),
                orElse(booking.useDefaults(), true));
    }

    private static InitialStock.Line toLine(InitialStockLineRequest line) {
        return new InitialStock.Line(line.barcode(), line.amount(), line.unit(), line.locationId(), line.dueDate(),
                line.chillFrom(), line.price(), line.storeId(), line.purchasedOn(), orElse(line.opened(), false),
                line.containerTypeId(), line.tareWeight(), line.note(), orElse(line.confirmNotFreezable(), false));
    }

    public ProductDraft toDraft(ProductUpdateRequest request) {
        return new ProductDraft(request.name(), request.description(), request.kind(), request.labelText(),
                request.active(),
                new ProductLinks(request.productGroupId(), request.parentProductId(), request.stockUnitId(),
                        request.purchaseUnitId(), request.consumeUnitId(), request.defaultContainerTypeId(),
                        request.defaultLocationId(), request.consumeLocationId(), request.defaultStoreId()),
                new ProductBehaviour(request.stockTracked(), request.checkStockInRecipes(), request.freezable(),
                        request.openedCountsAsMissing(), request.moveOnOpen()),
                new ProductAmounts(request.quickConsumeAmount(), request.minStockAmount(), request.tareWeight()),
                new ShelfLife(request.dueType(), request.neverExpires(), request.defaultDueDays(),
                        request.dueDaysAfterOpen(), request.dueDaysAfterFreezing(), request.dueDaysAfterThawing(),
                        request.chillMode(), request.chillDays()),
                toDraft(request.nutrition()), request.keyIds());
    }

    public ProductResponse toResponse(ProductView view) {
        return toResponse(view, null);
    }

    public ProductResponse toResponse(CreatedProduct created) {
        return toResponse(created.product(), created.initialStock());
    }

    private ProductResponse toResponse(ProductView view, @Nullable BookedInitialStock booked) {
        ProductBehaviour behaviour = view.behaviour();
        ProductAmounts amounts = view.amounts();
        ShelfLife shelfLife = view.shelfLife();
        return new ProductResponse(view.id(), view.version(), view.name(), view.description(), view.kind(),
                view.labelText(), view.pictureFileId(), view.active(), ref(view.productGroup()),
                ref(view.parentProduct()), units.toRef(view.stockUnit()), unitRef(view.purchaseUnit()),
                unitRef(view.consumeUnit()), ref(view.defaultContainerType()), ref(view.defaultLocation()),
                ref(view.consumeLocation()), ref(view.defaultStore()), behaviour.stockTracked(),
                behaviour.checkStockInRecipes(), behaviour.freezable(), behaviour.openedCountsAsMissing(),
                behaviour.moveOnOpen(), amounts.quickConsumeAmount(), amounts.minStockAmount(), amounts.tareWeight(),
                shelfLife.dueType(), shelfLife.neverExpires(), shelfLife.defaultDueDays(), shelfLife.dueDaysAfterOpen(),
                shelfLife.dueDaysAfterFreezing(), shelfLife.dueDaysAfterThawing(), shelfLife.chillMode(),
                shelfLife.chillDays(), toResponse(view.nutrition()), view.keys().stream()
                        .map(key -> new ProductKeyResponse(key.id(), key.name(), key.color(), key.active())).toList(),
                toResponse(view.uses()), view.createdAt(), booked == null ? null
                        : new BookedInitialStockResponse(booked.transactionId(), booked.type()));
    }

    private static ProductUsageResponse toResponse(UseCounts uses) {
        return new ProductUsageResponse(uses.of(RecordUse.PRODUCT_CHILDREN), uses.of(RecordUse.PRODUCT_STOCK_ENTRIES),
                uses.of(RecordUse.PRODUCT_BOOKINGS), uses.of(RecordUse.PRODUCT_RECIPES),
                uses.of(RecordUse.PRODUCT_SHOPPING_ITEMS), uses.total());
    }

    private static @Nullable NutritionDraft toDraft(@Nullable NutritionRequest request) {
        return request == null ? null : new NutritionDraft(request.refAmount(), request.refUnitId(),
                new NutritionValues(request.energyKcal(), request.fat(), request.saturatedFat(),
                        request.carbohydrates(), request.sugar(), request.fibre(), request.protein(), request.salt()));
    }

    private @Nullable NutritionResponse toResponse(@Nullable NutritionView view) {
        if (view == null) {
            return null;
        }
        NutritionValues values = view.values();
        return new NutritionResponse(view.refAmount(), units.toRef(view.refUnit()), values.energyKcal(),
                values.energyKj(), values.fat(), values.saturatedFat(), values.carbohydrates(), values.sugar(),
                values.fibre(), values.protein(), values.salt(),
                view.warnings() == null ? null : warnings(view.warnings()));
    }

    /** FM-NU-4, on the fields of {@code nutrition}. */
    static List<NutritionWarningResponse> warnings(Collection<NutritionWarning> warnings) {
        return warnings.stream().sorted()
                .map(warning -> new NutritionWarningResponse(NUTRITION_PREFIX + warning.field(), warning)).toList();
    }

    private @Nullable UnitRef unitRef(@Nullable UnitSummary unit) {
        return unit == null ? null : units.toRef(unit);
    }

    private static @Nullable Ref ref(@Nullable RecordRef record) {
        return record == null ? null : new Ref(record.id(), record.name());
    }

    private static <T> T orElse(@Nullable T value, T fallback) {
        return Objects.requireNonNullElse(value, fallback);
    }
}
