package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.CsvFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/** W06.5: an export never leaves out products silently. */
class ProductExportServiceTest {

    @Test
    void moreProductsThanAFileCanHave_areRefused() {
        ProductQuery query = mock(ProductQuery.class);
        when(query.find(any(), any())).thenReturn(new PageImpl<>(List.of(mock(Product.class)),
                PageRequest.of(0, 1), ProductCsv.MAX_ROWS + 1L));
        ProductExportService exports = new ProductExportService(query, mock(ProductNamesReader.class));

        assertThatThrownBy(() -> exports.export(mock(ProductFilter.class), Sort.unsorted(), CsvFormat.Dialect.COMMA))
                .isInstanceOfSatisfying(BusinessRuleException.class, refused -> {
                    assertThat(refused.getCode()).isEqualTo(ErrorCodes.EXPORT_TOO_LARGE);
                    assertThat(refused.getArgs()).containsExactly(ProductCsv.MAX_ROWS);
                });
    }
}
