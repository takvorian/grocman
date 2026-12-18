package archfixture.nativesql;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public class RawStatementUser {

    Statement statement(Connection connection) throws SQLException {
        return connection.createStatement();
    }
}
