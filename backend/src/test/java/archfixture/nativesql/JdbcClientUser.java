package archfixture.nativesql;

import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcClientUser {

    Integer count(JdbcClient jdbc) {
        return jdbc.sql("select count(*) from test_item").query(Integer.class).single();
    }
}
