package de.tiktak.grocman.security.persistence;

import de.tiktak.grocman.security.domain.Role;
import de.tiktak.grocman.security.domain.SystemRole;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoleRepository extends JpaRepository<Role, Long> {

    boolean existsByNormalizedName(String normalizedName);

    Optional<Role> findByNormalizedName(String normalizedName);

    Optional<Role> findBySystemKey(SystemRole systemKey);

    /**
     * The shipped role locked for update. W24.4: every change that could take away the last administrator locks the
     * administrator role first, so that such changes run one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Role r where r.systemKey = :systemKey")
    Optional<Role> findForUpdateBySystemKey(@Param("systemKey") SystemRole systemKey);

    /** The roles with their permissions in one query (a page of the role list without N+1). */
    @Query("select distinct r from Role r left join fetch r.permissions where r.id in :ids")
    List<Role> findWithPermissionsByIdIn(@Param("ids") Collection<Long> ids);

    /** Number of users per role, for the given roles; roles without users are missing. */
    @Query("select new de.tiktak.grocman.security.persistence.RoleUsage(r.id, count(u)) from UserAccount u "
            + "join u.roles r where r.id in :ids group by r.id")
    List<RoleUsage> countUsersByRoleIdIn(@Param("ids") Collection<Long> ids);
}
