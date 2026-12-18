package archfixture.nativesql;

import org.hibernate.annotations.SQLRestriction;

@SQLRestriction("deleted = false")
public class SqlRestrictionEntity {
}
