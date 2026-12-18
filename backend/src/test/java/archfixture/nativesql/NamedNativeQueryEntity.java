package archfixture.nativesql;

import jakarta.persistence.NamedNativeQuery;

@NamedNativeQuery(name = "all", query = "select * from test_item")
public class NamedNativeQueryEntity {
}
