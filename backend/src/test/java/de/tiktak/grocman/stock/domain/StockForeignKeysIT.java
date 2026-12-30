package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.testsupport.IntegrationTest;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Q-NF-2: a record deleted while it is booked is answered with 409, whichever foreign key notices. */
@IntegrationTest
class StockForeignKeysIT {

    /** Products and entries are locked; a barcode belongs to its product; transactions are never deleted. */
    private static final Set<String> LOCKED = Set.of("fk_stock_entry_product", "fk_stock_entry_product_barcode",
            "fk_stock_booking_product", "fk_stock_booking_product_barcode_old", "fk_stock_booking_product_barcode_new",
            "fk_stock_booking_stock_entry", "fk_stock_booking_transaction",
            "fk_stock_transaction_reverses", "fk_stock_transaction_reversed_by");

    @Autowired
    private DataSource dataSource;

    @Test // FM-BK-1
    void references_areAllRecognised() throws SQLException {
        Set<String> names = new HashSet<>();
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            for (String table : List.of("stock_entry", "stock_transaction", "stock_booking")) {
                for (String stored : List.of(table, table.toUpperCase(Locale.ROOT))) {
                    try (ResultSet keys = metaData.getImportedKeys(connection.getCatalog(), connection.getSchema(),
                            stored)) {
                        while (keys.next()) {
                            names.add(keys.getString("FK_NAME").toLowerCase(Locale.ROOT));
                        }
                    }
                }
            }
        }

        assertThat(names).containsAll(LOCKED);
        names.removeAll(LOCKED);
        assertThat(StockLedger.REFERENCE_FOREIGN_KEYS).containsExactlyInAnyOrderElementsOf(names);
    }
}
