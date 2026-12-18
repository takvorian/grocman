package archfixture.nativesql;

import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

public class NamedJdbcTemplateUser {

    Integer count(NamedParameterJdbcTemplate jdbc) {
        return jdbc.queryForObject("select count(*) from test_item", Map.of(), Integer.class);
    }
}
