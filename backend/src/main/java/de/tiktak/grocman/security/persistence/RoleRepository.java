package de.tiktak.grocman.security.persistence;

import de.tiktak.grocman.security.domain.Role;
import de.tiktak.grocman.security.domain.SystemRole;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, Long> {

    Optional<Role> findBySystemKey(SystemRole systemKey);
}
