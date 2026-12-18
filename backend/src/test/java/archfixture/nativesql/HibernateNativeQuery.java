package archfixture.nativesql;

import java.util.List;
import org.hibernate.Session;

public class HibernateNativeQuery {

    List<Integer> all(Session session) {
        return session.createNativeQuery("select 1", Integer.class).list();
    }
}
