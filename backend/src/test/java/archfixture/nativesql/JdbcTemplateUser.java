package archfixture.nativesql;

import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcTemplateUser {

    Integer count(JdbcTemplate jdbc) {
        return jdbc.queryForObject("select count(*) from test_item", Integer.class);
    }
}
