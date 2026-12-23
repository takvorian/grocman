package de.tiktak.grocman.label.persistence;

import de.tiktak.grocman.label.domain.PrintListEntry;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Every query names the user: nobody reaches the list of someone else (W27.6). */
public interface PrintListEntryRepository extends JpaRepository<PrintListEntry, Long> {

    /** The list in the order the products were added. */
    List<PrintListEntry> findByUserIdOrderById(long userId);

    Optional<PrintListEntry> findByIdAndUserId(long id, long userId);
}
