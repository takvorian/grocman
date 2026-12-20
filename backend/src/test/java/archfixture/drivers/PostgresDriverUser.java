package archfixture.drivers;

/** Depends on a class of a JDBC driver: breaks the driver rule. */
public class PostgresDriverUser {

    int majorVersion() {
        return new org.postgresql.Driver().getMajorVersion();
    }
}
