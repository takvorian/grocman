package archfixture.drivers;

/** Depends on a class of a JDBC driver: breaks the driver rule. */
public class MariaDbDriverUser {

    boolean serverPrepared(String url) throws java.sql.SQLException {
        return org.mariadb.jdbc.Configuration.parse(url).useServerPrepStmts();
    }
}
