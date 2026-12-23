package de.tiktak.grocman.label.persistence;

import de.tiktak.grocman.label.domain.LabelFormat;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LabelFormatRepository extends JpaRepository<LabelFormat, Long> {

    Page<LabelFormat> findByActive(boolean active, Pageable pageable);

    boolean existsByNormalizedName(String normalizedName);

    boolean existsByNormalizedNameAndIdNot(String normalizedName, long id);
}
