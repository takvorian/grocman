package archfixture.persistence;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Bulk JPQL update that would bypass audit columns and optimistic locking. */
public interface BulkUpdateRepository {

    @Modifying
    @Query("  UPDATE TestItem t SET t.name = 'x'")
    int renameAll();

    @Modifying
    @Query("delete from TestItem t where t.name = 'x'")
    int deleteTechnical();
}
