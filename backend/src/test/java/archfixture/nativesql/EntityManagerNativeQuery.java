package archfixture.nativesql;

import jakarta.persistence.EntityManager;
import java.util.List;

public class EntityManagerNativeQuery {

    List<?> all(EntityManager entityManager) {
        return entityManager.createNativeQuery("select * from test_item").getResultList();
    }
}
