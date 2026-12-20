package archfixture.drivers;

/** Depends on a class of a JDBC driver: breaks the driver rule. */
public class H2DriverUser {

    int majorVersion() {
        return new org.h2.Driver().getMajorVersion();
    }
}
