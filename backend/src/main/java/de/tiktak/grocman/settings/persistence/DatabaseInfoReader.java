package de.tiktak.grocman.settings.persistence;

import de.tiktak.grocman.settings.domain.DatabaseInfo;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.stereotype.Repository;

/** Reads product name and version of the connected database from the JDBC metadata (no SQL). */
@Repository
public class DatabaseInfoReader {

    private final DataSource dataSource;

    public DatabaseInfoReader(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public DatabaseInfo read() {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            return new DatabaseInfo(metaData.getDatabaseProductName(), metaData.getDatabaseProductVersion());
        } catch (SQLException e) {
            throw new DataAccessResourceFailureException("Cannot read the database metadata", e);
        }
    }
}
