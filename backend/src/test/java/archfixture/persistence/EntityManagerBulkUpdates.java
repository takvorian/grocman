package archfixture.persistence;

import jakarta.persistence.EntityManager;
import org.hibernate.Session;

/** Bulk changes through the EntityManager and Hibernate's session (five violations). */
public class EntityManagerBulkUpdates {

    int jpql(EntityManager entityManager) {
        return entityManager.createQuery("update TestItem t set t.name = 'x'").executeUpdate();
    }

    Object criteria(EntityManager entityManager) {
        return entityManager.getCriteriaBuilder().createCriteriaUpdate(Object.class);
    }

    Object criteriaDelete(EntityManager entityManager) {
        return entityManager.getCriteriaBuilder().createCriteriaDelete(Object.class);
    }

    int hibernate(Session session) {
        return session.createMutationQuery("update TestItem t set t.name = 'x'").executeUpdate();
    }
}
