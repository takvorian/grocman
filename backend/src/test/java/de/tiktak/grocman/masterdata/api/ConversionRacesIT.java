package de.tiktak.grocman.masterdata.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.ConversionDraft;
import de.tiktak.grocman.masterdata.domain.ConversionFilter;
import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.ProductAmounts;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitConversionService;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/** A request about a conversion while an import saves those of the same product (FM-U-1, FM-IMP-2): 409, never 500. */
@IntegrationTest
class ConversionRacesIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitConversionService conversions;

    @Autowired
    private ProductService products;

    @Autowired
    private ProductSync sync;

    @Autowired
    private UnitService units;

    @Autowired
    private PlatformTransactionManager transactions;

    private UnitApi api;
    private long product;
    private long piece;
    private long gram;

    @BeforeEach
    void setUp() {
        api = new UnitApi(mvc, json);
        piece = shipped(ShippedUnit.PIECE);
        gram = shipped(ShippedUnit.GRAM);
        ProductLinks links = new ProductLinks(null, null, gram, null, null, null, null, null, null);
        product = products.create(new ProductDraft("Product " + UUID.randomUUID(), null, ProductKind.FOOD, null, true,
                links, ProductBehaviour.DEFAULT, new ProductAmounts(null, null, null),
                new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, ChillMode.NONE, null), null,
                List.of()), false).id();
    }

    private long shipped(ShippedUnit unit) {
        return units.findShipped(unit).orElseThrow().id();
    }

    private ConversionView stored(long to) {
        return conversions.createForProduct(product, new ConversionDraft(piece, to, BigDecimal.TEN, null));
    }

    private ProductSync.OwnConversion ofImport(ConversionView present) {
        return new ProductSync.OwnConversion(product, null, present == null ? null : present.id(),
                present == null ? 0 : present.version(), new ConversionDraft(piece, gram, new BigDecimal("60"), null));
    }

    /** The import has saved its conversion but not yet committed when the request arrives. */
    private void requireConflict(ConversionView present, String code, Callable<ResultActions> request)
            throws Exception {
        HeldTransactions.readCommitted(transactions).race(
                () -> sync.save(List.of(), List.of(ofImport(present)), Map.of()), () -> {
                    try {
                        request.call().andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(code));
                    } catch (Exception failed) {
                        throw new IllegalStateException(failed);
                    }
                });
        assertThat(conversions.list(new ConversionFilter(null, ConversionScope.PRODUCT, product, null),
                PageRequest.of(0, 10)).getContent())
                .filteredOn(view -> view.toUnit().id() == gram).singleElement()
                .satisfies(view -> assertThat(view.factor()).isEqualByComparingTo("60"));
    }

    @Test
    void create_whileTheImportCreatesThePair() throws Exception {
        Map<String, Object> body = UnitApi.conversion(gram, piece, "3");
        body.put("productId", product);
        requireConflict(null, ErrorCodes.CONVERSION_EXISTS, () -> api.postJson(UnitApi.CONVERSIONS, body,
                UnitApi.WRITER));
    }

    @Test
    void update_whileTheImportChangesIt() throws Exception {
        ConversionView present = stored(gram);
        requireConflict(present, ErrorCodes.CONCURRENT_MODIFICATION, () -> api.putJson(
                UnitApi.CONVERSIONS + "/" + present.id(), UnitApi.withVersion(UnitApi.conversion(piece, gram, "7"),
                        present.version()), UnitApi.WRITER));
    }

    @Test
    void update_toThePairTheImportCreates() throws Exception {
        ConversionView other = stored(shipped(ShippedUnit.KILOGRAM));
        requireConflict(null, ErrorCodes.CONVERSION_EXISTS, () -> api.putJson(
                UnitApi.CONVERSIONS + "/" + other.id(), UnitApi.withVersion(UnitApi.conversion(piece, gram, "7"),
                        other.version()), UnitApi.WRITER));
    }

    @Test
    void delete_whileTheImportChangesIt() throws Exception {
        ConversionView present = stored(gram);
        requireConflict(present, ErrorCodes.CONCURRENT_MODIFICATION, () -> api.deleteAs(
                UnitApi.CONVERSIONS + "/" + present.id(), present.version(), UnitApi.WRITER));
    }
}
