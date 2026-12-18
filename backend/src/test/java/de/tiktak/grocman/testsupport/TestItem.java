package de.tiktak.grocman.testsupport;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Test-only entity (table {@code test_item}) that exercises {@link BaseEntity} on all three databases. */
@Entity
public class TestItem extends BaseEntity {

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Column(precision = 15, scale = 4)
    private BigDecimal amount;

    private LocalDate bestBefore;

    private Instant happenedAt;

    /** Plain column with a foreign key to {@code test_item(id)}, to provoke foreign-key violations. */
    private Long parentId;

    protected TestItem() {
    }

    public TestItem(String name, BigDecimal amount, LocalDate bestBefore, Instant happenedAt) {
        this.name = name;
        this.amount = amount;
        this.bestBefore = bestBefore;
        this.happenedAt = happenedAt;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getBestBefore() {
        return bestBefore;
    }

    public Instant getHappenedAt() {
        return happenedAt;
    }

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }
}
