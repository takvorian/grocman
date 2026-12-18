package de.tiktak.grocman.testsupport;

import java.math.BigDecimal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TestItemRepository extends JpaRepository<TestItem, Long> {

    Page<TestItem> findByAmount(BigDecimal amount, Pageable pageable);
}
