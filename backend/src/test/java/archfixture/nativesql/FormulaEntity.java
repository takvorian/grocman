package archfixture.nativesql;

import org.hibernate.annotations.Formula;

public class FormulaEntity {

    @Formula("upper(name)")
    String upperName;
}
