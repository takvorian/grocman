package archfixture.nativesql;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;

public class MetadataReaderElsewhere {

    String product(DataSource dataSource) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return connection.getMetaData().getDatabaseProductName();
        }
    }
}
