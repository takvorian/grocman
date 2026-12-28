package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.testsupport.IntegrationTest;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * A record deleted while another one that refers to it is saved is noticed only by a foreign key, which the services
 * recognise by its name (409 {@code CONCURRENT_MODIFICATION}). This compares their lists with the foreign keys the
 * database really has: a missing or misspelt name would answer {@code CONSTRAINT_VIOLATION}. The behaviour itself is
 * tested in {@link ProductRacesIT} and {@link BarcodeRacesIT}.
 */
@IntegrationTest
class ReferenceForeignKeysIT {

    /** The picture is set by the picture service, which stores the file in the same transaction. */
    private static final String PICTURE = "fk_product_picture_file";
    /** Rows of the product itself, written together with it. */
    private static final String TAGGED_PRODUCT = "fk_product_key_product";
    /** The booking that records the price: written before it in the same transaction, never deleted. */
    private static final String BOOKING = "fk_product_price_stock_transaction";
    /** Owners whose row the services lock before they save. */
    private static final Set<String> LOCKED_OWNERS = Set.of("fk_product_barcode_product", "fk_unit_conversion_product",
            "fk_unit_conversion_product_barcode", "fk_product_transition_product", "fk_product_price_product",
            "fk_product_price_barcode");

    @Autowired
    private DataSource dataSource;

    @Test // FM-P-1, FM-P-2, FM-K-4
    void productReferences_areAllRecognised() throws SQLException {
        assertThat(ProductService.REFERENCE_FOREIGN_KEYS).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(
                without(foreignKeys("product", "product_key"), Set.of(PICTURE, TAGGED_PRODUCT)));
    }

    @Test // FM-P-4
    void barcodeReferences_areAllRecognised() throws SQLException {
        assertThat(ProductBarcodes.REFERENCE_FOREIGN_KEYS).containsExactlyInAnyOrderElementsOf(
                without(foreignKeys("product_barcode"), LOCKED_OWNERS));
    }

    @Test // FM-U-1
    void conversionReferences_areAllRecognised() throws SQLException {
        assertThat(UnitConversionService.REFERENCE_FOREIGN_KEYS).containsExactlyInAnyOrderElementsOf(
                without(foreignKeys("unit_conversion"), LOCKED_OWNERS));
    }

    @Test // FM-ST-1
    void transitionReferences_areAllRecognised() throws SQLException {
        assertThat(ProductTransitionService.REFERENCE_FOREIGN_KEYS).containsExactlyInAnyOrderElementsOf(
                without(foreignKeys("product_transition"), LOCKED_OWNERS));
    }

    @Test // FM-PR-1
    void priceReferences_areAllRecognised() throws SQLException {
        assertThat(ProductPriceService.REFERENCE_FOREIGN_KEYS).containsExactlyInAnyOrderElementsOf(
                without(without(foreignKeys("product_price"), LOCKED_OWNERS), Set.of(BOOKING)));
    }

    private static Set<String> without(Collection<String> names, Set<String> excluded) {
        assertThat(names).containsAnyElementsOf(excluded);
        return names.stream().filter(name -> !excluded.contains(name)).collect(Collectors.toCollection(TreeSet::new));
    }

    /** The names of the foreign keys of the tables, in lower case whatever case the database stores. */
    private Set<String> foreignKeys(String... tables) throws SQLException {
        Set<String> names = new HashSet<>();
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            for (String table : tables) {
                for (String stored : Stream.of(table, table.toUpperCase(Locale.ROOT)).toList()) {
                    try (ResultSet keys = metaData.getImportedKeys(connection.getCatalog(), connection.getSchema(),
                            stored)) {
                        while (keys.next()) {
                            names.add(keys.getString("FK_NAME").toLowerCase(Locale.ROOT));
                        }
                    }
                }
            }
        }
        return names;
    }
}
