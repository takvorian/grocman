package de.tiktak.grocman.testsupport;

/** The database of {@link OwnDatabaseIntegrationTest}. */
public class OwnDatabaseInitializer extends TestDatabaseInitializer {

    static final String DATABASE = "grocman_own";

    public OwnDatabaseInitializer() {
        super(DATABASE);
    }
}
