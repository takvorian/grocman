package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.UnitConversionService.OfProduct;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;

/** FM-U-1, FM-IMP-1: conversions of many products saved at once keep the rules of a single save, all or nothing. */
@IntegrationTest
class ConversionsOfManyProductsIT {

    private static final long UNKNOWN = 999_999_999L;

    @Autowired
    private UnitConversionService conversions;

    @Autowired
    private ProductService products;

    @Autowired
    private UnitService units;

    private long first;
    private long second;
    private long gram;
    private long kilo;
    private long piece;

    @BeforeEach
    void setUp() {
        gram = shipped(ShippedUnit.GRAM);
        kilo = shipped(ShippedUnit.KILOGRAM);
        piece = shipped(ShippedUnit.PIECE);
        first = product();
        second = product();
    }

    private long shipped(ShippedUnit unit) {
        return units.findShipped(unit).orElseThrow().id();
    }

    private long product() {
        return products.create(new ProductDraft("Product " + UUID.randomUUID(), null, ProductKind.FOOD, null, true,
                new ProductLinks(null, null, gram, null, null, null, null, null, null), ProductBehaviour.DEFAULT,
                new ProductAmounts(null, null, null),
                new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, ChillMode.NONE, null), null,
                List.of()), false).id();
    }

    private static ConversionDraft draft(long from, long to, String factor) {
        return new ConversionDraft(from, to, new BigDecimal(factor), null);
    }

    private OfProduct piecesOfSecond() {
        return new OfProduct(second, null, 0, draft(piece, gram, "9"));
    }

    private List<ConversionView> of(long productId) {
        return conversions.list(new ConversionFilter(null, ConversionScope.PRODUCT, productId, null),
                Pageable.ofSize(20)).getContent();
    }

    /** Nothing of the call is saved, not even what is right. */
    private void assertConflict(OfProduct wrong, String code) {
        assertThatThrownBy(() -> conversions.saveForProducts(List.of(piecesOfSecond(), wrong)))
                .isInstanceOfSatisfying(ConflictException.class,
                        refused -> assertThat(refused.getCode()).isEqualTo(code));
        assertThat(of(second)).isEmpty();
    }

    private void assertInvalid(OfProduct wrong, String field, String code) {
        assertThatThrownBy(() -> conversions.saveForProducts(List.of(piecesOfSecond(), wrong)))
                .isInstanceOfSatisfying(ValidationException.class, refused -> assertThat(refused.getViolations())
                        .extracting(FieldViolation::field, FieldViolation::code)
                        .containsExactly(tuple(field, code)));
        assertThat(of(second)).isEmpty();
    }

    @Test // FM-U-1: new and changed ones together, answered in their order; a pair given up can be taken
    void newAndChanged() {
        ConversionView present = conversions.createForProduct(first, draft(piece, gram, "100"));

        List<ConversionView> saved = conversions.saveForProducts(List.of(piecesOfSecond(),
                new OfProduct(first, present.id(), present.version(), draft(kilo, piece, "5")),
                new OfProduct(first, null, 0, draft(gram, piece, "0.02"))));

        assertThat(saved).extracting(view -> view.product().id()).containsExactly(second, first, first);
        assertThat(saved.get(1).id()).isEqualTo(present.id());
        assertThat(saved.get(1).version()).isEqualTo(present.version() + 1);
        assertThat(of(first)).extracting(view -> view.factor().stripTrailingZeros().toPlainString())
                .containsExactlyInAnyOrder("5", "0.02");
        assertThat(of(second)).hasSize(1);
    }

    @Test // FM-U-1: one conversion per pair and product, whatever its direction, stored or in the same call
    void pairTwice_isRefused() {
        ConversionView present = conversions.createForProduct(first, draft(piece, gram, "100"));
        ConversionView other = conversions.createForProduct(first, draft(piece, kilo, "2"));

        assertConflict(new OfProduct(first, null, 0, draft(gram, piece, "3")), ErrorCodes.CONVERSION_EXISTS);
        assertConflict(new OfProduct(first, other.id(), other.version(), draft(gram, piece, "3")),
                ErrorCodes.CONVERSION_EXISTS);
        assertConflict(new OfProduct(second, null, 0, draft(gram, piece, "3")), ErrorCodes.CONVERSION_EXISTS);
        assertThat(of(first)).containsExactlyInAnyOrder(present, other);
    }

    @Test // API-C: a change needs the present version of a conversion of this product
    void outdatedOrForeign_isRefused() {
        ConversionView present = conversions.createForProduct(first, draft(piece, gram, "100"));

        assertConflict(new OfProduct(first, present.id(), present.version() + 1, draft(piece, gram, "3")),
                ErrorCodes.CONCURRENT_MODIFICATION);
        assertThatThrownBy(() -> conversions.saveForProducts(List.of(
                new OfProduct(second, present.id(), present.version(), draft(piece, gram, "3")))))
                .isInstanceOf(NotFoundException.class);
        assertThat(of(first)).containsExactly(present);
    }

    @Test // FM-U-1: product and units have to exist, and the units differ
    void unknownRecords_areRefused() {
        assertInvalid(new OfProduct(UNKNOWN, null, 0, draft(piece, gram, "3")), ConversionContexts.PRODUCT_FIELD,
                ErrorCodes.FIELD_UNKNOWN_ID);
        assertInvalid(new OfProduct(first, null, 0, draft(UNKNOWN, gram, "3")),
                UnitConversionService.FROM_UNIT_FIELD, ErrorCodes.FIELD_UNIT_UNKNOWN);
        assertInvalid(new OfProduct(first, null, 0, draft(piece, UNKNOWN, "3")), UnitConversionService.TO_UNIT_FIELD,
                ErrorCodes.FIELD_UNIT_UNKNOWN);
        assertInvalid(new OfProduct(first, null, 0, draft(gram, gram, "3")), UnitConversionService.TO_UNIT_FIELD,
                ErrorCodes.FIELD_SAME_UNIT);
    }
}
