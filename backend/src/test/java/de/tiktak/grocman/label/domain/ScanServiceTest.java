package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.masterdata.domain.ProductBarcodeService;
import de.tiktak.grocman.masterdata.domain.ProductLookup;
import de.tiktak.grocman.masterdata.domain.ScannedProduct;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/** Labels printed by Grocy (FM-QR-7): the import package will declare the bean that knows the mapping. */
class ScanServiceTest {

    private static final ScannedProduct LENTILS = new ScannedProduct(12, "Lentils", true, true, null,
            new UnitSummary(1, "Gram", "Grams", "g", 0, UnitKind.WEIGHT, true), null, null);

    private final ProductBarcodeService barcodes = mock();
    private final ProductLookup products = mock();
    private final StaticListableBeanFactory beans = new StaticListableBeanFactory();
    private final ScanService scans = new ScanService(barcodes, products,
            beans.getBeanProvider(GrocyProductNumbers.class));

    private void assertUnknownLabel(String code) {
        assertThatThrownBy(() -> scans.resolve(code)).isInstanceOf(NotFoundException.class)
                .hasMessage("LABEL_NOT_FOUND");
        verify(barcodes, never()).findByCode(anyString());
    }

    @Test // FM-QR-7: nothing was imported yet
    void grocyLabel_withoutImport_isUnknown() {
        when(products.findScanned(7)).thenReturn(Optional.of(LENTILS));
        assertUnknownLabel("grcy:p:7");
    }

    @Test // FM-QR-7, FM-IMP-1: Grocy's product 7 was imported as product 12
    void grocyLabel_isResolvedThroughTheImport() {
        beans.addBean("numbers", (GrocyProductNumbers) id -> id == 7 ? OptionalLong.of(12) : OptionalLong.empty());
        when(products.findScanned(12)).thenReturn(Optional.of(LENTILS));

        assertThat(scans.resolve("grcy:p:7")).isEqualTo(new ScannedCode(LENTILS, null));
        assertUnknownLabel("grcy:p:12");
    }
}
