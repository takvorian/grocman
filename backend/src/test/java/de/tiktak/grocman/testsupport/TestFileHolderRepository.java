package de.tiktak.grocman.testsupport;

import org.springframework.data.jpa.repository.JpaRepository;

/** Rows of the test-only table {@code test_file_holder}. */
public interface TestFileHolderRepository extends JpaRepository<TestFileHolder, Long> {
}
