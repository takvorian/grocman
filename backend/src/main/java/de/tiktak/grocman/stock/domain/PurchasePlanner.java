package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductBarcode;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.ReferencedUnits;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Turns the lines of a purchase into what is booked: checks them, fills in the proposals of the product (FM-BK-7,
 * FM-BK-12, FM-CH-1, FM-CT-2) and converts the amounts (FM-U-5). The preview shows the same plan, so it never promises
 * anything else than the booking does, with one exception: where the purchase unit of the product does not convert, the
 * preview proposes the stock unit, while a booking without a unit is refused. Whoever wrote "2" of something sold in
 * packages must not get 2 grams without having seen it. The number of queries does not depend on the number of lines.
 *
 * <p>A price is never filled in: the preview of a purchase only shows a proposal beside the line
 * ({@link PurchaseLinePrices}).
 */
@Component
class PurchasePlanner {

    private static final String AMOUNT_FIELD = "amount";
    private static final String UNIT_FIELD = "unit";
    private static final String BARCODE_FIELD = "productBarcodeId";
    /** What a conversion is made from, besides the product; the names of {@link PurchaseDraft.Line}. */
    private static final Set<String> CONVERTED_FIELDS = Set.of(AMOUNT_FIELD, UNIT_FIELD, BARCODE_FIELD);

    private final RecordReferences references;
    private final UnitService units;
    private final UnitConversionResolver resolver;
    private final InstallationCalendar calendar;

    PurchasePlanner(RecordReferences references, UnitService units, UnitConversionResolver resolver,
            InstallationCalendar calendar) {
        this.references = references;
        this.units = units;
        this.resolver = resolver;
        this.calendar = calendar;
    }

    /**
     * @param products those of the lines that exist, by id; locked when the plan is booked
     * @param booking whether the plan is booked: then nothing may be missing
     * @param violations what the caller has found so far; all violations are reported together
     * @throws ValidationException 400 with every violated rule, also for amounts that do not convert into the stock
     *     unit ({@code CONVERSION_NOT_FOUND}, {@code CONVERSION_OUT_OF_RANGE})
     */
    List<PlannedPurchaseLine> plan(PurchaseDraft draft, Map<Long, Product> products, Instant occurredAt,
            boolean booking, List<FieldViolation> violations) {
        return plan(draft, FieldPaths::line, products, occurredAt, booking, violations);
    }

    /**
     * Likewise for lines that stand among others in their request, such as found entries among corrections (FM-BK-16).
     *
     * @param paths what stands before the names of the fields of a line, by its index in {@code draft}
     */
    List<PlannedPurchaseLine> plan(PurchaseDraft draft, IntFunction<String> paths, Map<Long, Product> products,
            Instant occurredAt, boolean booking, List<FieldViolation> violations) {
        List<LineAt> filled = filled(draft, paths, products, occurredAt, booking, violations);
        List<PlannedPurchaseLine> converted = converted(booking ? filled : withUsableUnits(filled), violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return converted;
    }

    /**
     * Adds what a preview of the lines would refuse, but for the conversion of their amounts: that needs a product that
     * is saved with its barcodes (FM-P-6).
     */
    void review(PurchaseDraft draft, IntFunction<String> paths, Map<Long, Product> products, Instant occurredAt,
            List<FieldViolation> violations) {
        filled(draft, paths, products, occurredAt, false, violations);
    }

    /** The lines whose amounts can be converted, with their proposals. */
    private List<LineAt> filled(PurchaseDraft draft, IntFunction<String> paths, Map<Long, Product> products,
            Instant occurredAt, boolean booking, List<FieldViolation> violations) {
        List<PurchaseDraft.Line> lines = draft.lines();
        references.preload(products.values(), new RecordReferences.Ids(
                ids(lines, PurchaseDraft.Line::locationId), ids(lines, PurchaseDraft.Line::storeId),
                ids(lines, PurchaseDraft.Line::containerTypeId), ids(lines, PurchaseDraft.Line::productBarcodeId)));
        LocalDate day = calendar.dayOf(occurredAt);
        Rules rules = new Rules(day, draft.useDefaults(), booking, units.findReferenced(
                lines.stream().map(PurchaseDraft.Line::unit).filter(Objects::nonNull).toList()));
        List<LineAt> planned = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            PurchaseDraft.Line line = lines.get(index);
            String path = paths.apply(index);
            Product product = products.get(line.productId());
            if (isPurchasable(product, path, violations)) {
                List<FieldViolation> found = new ArrayList<>();
                PlannedPurchaseLine next = plan(line, product, path, rules, found);
                if (found.stream().noneMatch(violation -> concernsConversion(violation, path))) {
                    planned.add(new LineAt(path, next, line.unit() == null)); // whatever else is wrong with the line
                }
                violations.addAll(found);
            }
        }
        return planned;
    }

    private static boolean concernsConversion(FieldViolation violation, String path) {
        return CONVERTED_FIELDS.contains(violation.field().substring(path.length()));
    }

    /**
     * @param path what stands before the names of its fields, e.g. {@code lines[2].}
     * @param unitProposed the unit, if there is one, is not from the user
     */
    private record LineAt(String path, PlannedPurchaseLine line, boolean unitProposed) {

        boolean isUnitUncertain() {
            return unitProposed && line.unit() != null && !line.unit().equals(line.product().getStockUnit());
        }

        LineAt withUnit(Unit unit) {
            return new LineAt(path, line.withUnit(unit), unitProposed);
        }
    }

    /**
     * @param day the day of the booking for the household
     * @param named the units the lines name
     */
    private record Rules(LocalDate day, boolean useDefaults, boolean booking, ReferencedUnits named) {

        <T> @Nullable T orDefault(@Nullable T given, @Nullable T proposal) {
            return given == null && useDefaults ? proposal : given;
        }

        /** Nothing for a field left empty on purpose. */
        <T> @Nullable T enteredOr(Patch<T> entered, @Nullable T proposal) {
            return entered.isPresent() || !useDefaults ? entered.orElse(null) : proposal;
        }
    }

    private static Set<Long> ids(Collection<PurchaseDraft.Line> lines,
            Function<PurchaseDraft.Line, @Nullable Long> id) {
        return lines.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    /** Why a product takes no new stock, {@code null} when it does. */
    static @Nullable String refusalOf(Product product) {
        if (!product.isActive()) {
            return ErrorCodes.FIELD_REFERENCE_INACTIVE;
        }
        return product.getBehaviour().stockTracked() ? null : ErrorCodes.FIELD_PRODUCT_NOT_STOCK_TRACKED; // FM-P-3
    }

    private static boolean isPurchasable(@Nullable Product product, String path, List<FieldViolation> violations) {
        String refusal = product == null ? ErrorCodes.FIELD_UNKNOWN_ID : refusalOf(product);
        if (refusal != null) {
            violations.add(new FieldViolation(path + "productId", refusal));
        }
        return refusal == null;
    }

    private PlannedPurchaseLine plan(PurchaseDraft.Line line, Product product, String path, Rules rules,
            List<FieldViolation> violations) {
        line.checkEmpty(path, violations);
        ProductBarcode barcode = references.barcode(path + BARCODE_FIELD, line.productBarcodeId(), product,
                violations);
        Unit unit = line.unit() == null ? rules.orDefault(null, usualUnit(product))
                : EnteredUnits.find(rules.named(), path + UNIT_FIELD, line.unit(), product, violations);
        Location location = references.location(path + "locationId", line.locationId(), violations);
        Location usual = product.getDefaultLocation();
        Location chosen = line.locationId() != null ? location
                : rules.orDefault(null, usual != null && usual.isActive() ? usual : null);
        if (rules.booking()) {
            require(path + AMOUNT_FIELD, line.amount(), violations);
            require(path + UNIT_FIELD, line.unit() == null ? unit : line.unit(), violations);
            require(path + "locationId", line.locationId() == null ? chosen : line.locationId(), violations);
        }
        FreezerPassage passage = FreezerPassage.between(null, chosen);
        PartChange.requireConfirmation(product, passage, path, rules.booking() && !line.freezingConfirmed(),
                violations);
        Dates dates = dates(line, product.getShelfLife(), passage, path, rules, violations);
        Container container = container(line, product, path, rules, violations);
        return new PlannedPurchaseLine(product, barcode, line.amount(), unit, null, chosen, dates.dueDate(),
                dates.chillFrom(), dates.purchasedOn(), line.price(),
                references.store(path + "storeId", line.storeId(), violations), dates.openedOn(),
                passage.frozenOn(null, rules.day()), container.type(), container.tareWeight(), line.note());
    }

    private static void require(String field, @Nullable Object value, List<FieldViolation> violations) {
        if (value == null) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_REQUIRED));
        }
    }

    private static Unit usualUnit(Product product) {
        return product.getPurchaseUnit() == null ? product.getStockUnit() : product.getPurchaseUnit();
    }

    private record Dates(@Nullable LocalDate purchasedOn, @Nullable LocalDate dueDate,
            @Nullable LocalDate chillFrom, @Nullable LocalDate openedOn) {
    }

    /**
     * What is bought opened was opened on the day it was bought (FM-BK-10). Without a purchase date nothing counts from
     * the purchase; opening and freezing then count from the day of the booking.
     */
    private Dates dates(PurchaseDraft.Line line, ShelfLife shelfLife, FreezerPassage passage, String path, Rules rules,
            List<FieldViolation> violations) {
        LocalDate purchasedOn = rules.enteredOr(line.empty().entered(EmptyField.PURCHASED_ON, line.purchasedOn()),
                rules.day());
        if (line.purchasedOn() != null && line.purchasedOn().isAfter(calendar.today())) {
            violations.add(new FieldViolation(path + "purchasedOn", ErrorCodes.FIELD_DATE_IN_FUTURE));
        }
        if (line.dueDate() != null && shelfLife.neverExpires()) {
            violations.add(new FieldViolation(path + "dueDate", ErrorCodes.FIELD_NEVER_EXPIRES)); // D35
        }
        LocalDate opened = purchasedOn == null ? rules.day() : purchasedOn;
        LocalDate openedOn = line.opened() ? opened : null;
        LocalDate usual = shelfLife.defaultDueDays() == null || shelfLife.neverExpires() || purchasedOn == null ? null
                : purchasedOn.plusDays(shelfLife.defaultDueDays());
        LocalDate dueDate = rules.enteredOr(line.empty().entered(EmptyField.DUE_DATE, line.dueDate()),
                DueDates.proposal(shelfLife, usual, passage, line.opened(), openedOn,
                        rules.day()));
        LocalDate chillFrom = rules.enteredOr(line.empty().entered(EmptyField.CHILL_FROM, line.chillFrom()),
                ChillDates.chillFrom(shelfLife, dueDate, purchasedOn));
        return new Dates(purchasedOn, dueDate, chillFrom, openedOn);
    }

    private record Container(@Nullable ContainerType type, @Nullable BigDecimal tareWeight) {
    }

    /**
     * FM-CT-2: the container type of the product, else its tare, else empty; a tare that is given wins. What the user
     * says is in no container has no tare to propose either.
     */
    private Container container(PurchaseDraft.Line line, Product product, String path, Rules rules,
            List<FieldViolation> violations) {
        ContainerType given = references.containerType(path + "containerTypeId", line.containerTypeId(), null,
                violations);
        ContainerType usual = product.getDefaultContainerType();
        ContainerType type = rules.enteredOr(line.empty().entered(EmptyField.CONTAINER_TYPE, given),
                usual != null && usual.isActive() ? usual : null);
        BigDecimal ofProduct = line.empty().has(EmptyField.CONTAINER_TYPE) ? null : product.getAmounts().tareWeight();
        return new Container(type, rules.enteredOr(line.empty().entered(EmptyField.TARE_WEIGHT, line.tareWeight()),
                type == null ? ofProduct : type.getTareWeight()));
    }

    /**
     * D62: a unit that does not convert is no proposal, such as the package of a product whose packages are known by
     * their barcodes only, on a line without one: the stock unit takes its place. One reading of the conversions.
     */
    private List<LineAt> withUsableUnits(List<LineAt> planned) {
        List<PlannedPurchaseLine> uncertain = planned.stream().filter(LineAt::isUnitUncertain).map(LineAt::line)
                .toList();
        Iterator<Resolution> resolutions = resolved(uncertain);
        return planned.stream().map(next -> next.isUnitUncertain()
                && resolutions.next() instanceof Resolution.NoPath ? next.withUnit(next.line().product().getStockUnit())
                : next).toList();
    }

    /** Of a line without an amount one unit. */
    private Iterator<Resolution> resolved(List<PlannedPurchaseLine> lines) {
        return lines.isEmpty() ? Collections.emptyIterator() : resolver.tryResolveEach(lines.stream()
                .map(line -> new ConversionQuery(line.amount() == null ? BigDecimal.ONE : line.amount(),
                        line.unit().getId(), line.product().getStockUnit().getId())).toList(),
                lines.stream().map(line -> ConversionContexts.withBarcode(line.product(),
                        line.barcode() == null ? null : line.barcode().getId())).toList()).iterator();
    }

    /** FM-U-5: the amounts in the stock units, all with one reading of the conversions. */
    private List<PlannedPurchaseLine> converted(List<LineAt> planned, List<FieldViolation> violations) {
        Iterator<Resolution> resolutions = resolved(planned.stream().map(LineAt::line)
                .filter(PlannedPurchaseLine::isConvertible).toList());
        return planned.stream().map(next -> next.line().isConvertible()
                ? next.line().withStockAmount(EnteredUnits.stockAmount(resolutions.next(), next.path(),
                        next.line().product(), violations)) : next.line()).toList();
    }
}
