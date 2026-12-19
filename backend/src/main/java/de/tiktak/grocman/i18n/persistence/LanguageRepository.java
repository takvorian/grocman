package de.tiktak.grocman.i18n.persistence;

import de.tiktak.grocman.i18n.domain.Language;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LanguageRepository extends JpaRepository<Language, Long> {

    Optional<Language> findByCode(String code);

    boolean existsByCode(String code);

    Page<Language> findByActiveTrue(Pageable pageable);

    /**
     * The language with a row lock until the end of the transaction ({@code SELECT … FOR UPDATE}): serialises the
     * start-up sync of instances that start at the same time.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Language l where l.code = :code")
    Optional<Language> lockByCode(@Param("code") String code);
}
