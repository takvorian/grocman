package de.tiktak.grocman.testsupport;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Negative;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoints for the shared API building blocks. {@code @TestComponent}: not picked up by component scanning,
 * tests add it with {@code @Import(TestItemController.class)} (so it never appears in the OpenAPI contract).
 * Every endpoint is open to any signed-in user.
 */
@TestComponent
@RestController
@RequestMapping("/api/v1/test-items")
public class TestItemController {

    public static final String TEST_RULE = "TEST_RULE";

    private final TestItemRepository repository;

    public TestItemController(TestItemRepository repository) {
        this.repository = repository;
    }

    /** Colour of a test item; only to exercise enum deserialization. */
    public enum Color { RED, GREEN }

    public record TestItemRequest(@NotBlank @Size(max = 100) @de.tiktak.grocman.common.validation.StorableText String name, @DecimalMin("0") @Amount BigDecimal amount,
            LocalDate bestBefore, Instant happenedAt, Boolean active, Color color, Integer quantity, Long parentId) {
    }

    /** Deliberately without bean validation: lets values reach the database (F7). */
    public record UncheckedItemRequest(String name, BigDecimal amount, Long parentId) {
    }

    /** Constraint on a type argument (L-A). */
    public record AmountsRequest(@NotNull List<@Amount BigDecimal> amounts) {
    }

    public record RenameRequest(@NotBlank String name, Long version) {
    }

    public record TestItemResponse(Long id, Long version, String name, BigDecimal amount, LocalDate bestBefore,
            Instant happenedAt) {

        static TestItemResponse of(TestItem item) {
            return new TestItemResponse(item.getId(), item.getVersion(), item.getName(), item.getAmount(),
                    item.getBestBefore(), item.getHappenedAt());
        }
    }

    @PostMapping
    @AuthenticatedEndpoint
    public ResponseEntity<TestItemResponse> create(@Valid @RequestBody TestItemRequest request) {
        // happenedAt is already truncated to microseconds by StrictInstantDeserializer (L3, N6b).
        TestItem item = repository.saveAndFlush(new TestItem(request.name(), request.amount(), request.bestBefore(),
                request.happenedAt()));
        return ResponseEntity.created(URI.create("/api/v1/test-items/" + item.getId()))
                .body(TestItemResponse.of(item));
    }

    @PostMapping("/unchecked")
    @AuthenticatedEndpoint
    public TestItemResponse createUnchecked(@RequestBody UncheckedItemRequest request) {
        TestItem item = new TestItem(request.name(), request.amount(), null, null);
        item.setParentId(request.parentId());
        return TestItemResponse.of(repository.saveAndFlush(item));
    }

    /** Throws a concurrency failure of the given kind, as the persistence layer would (Q-NF-2). */
    @PostMapping("/concurrency-failure/{kind}")
    @AuthenticatedEndpoint
    public void concurrencyFailure(@PathVariable String kind) {
        throw switch (kind) {
            case "optimistic" -> new org.springframework.orm.ObjectOptimisticLockingFailureException(TestItem.class, 1L);
            case "pessimistic" -> new org.springframework.dao.PessimisticLockingFailureException("locked");
            case "lock-acquisition" -> new org.springframework.dao.CannotAcquireLockException("lock wait timeout");
            case "jpa-optimistic" -> new jakarta.persistence.OptimisticLockException("stale");
            case "serialization" -> new org.springframework.orm.jpa.JpaSystemException(new RuntimeException(
                    new java.sql.SQLException("could not serialize access", "40001")));
            case "deadlock" -> new org.springframework.orm.jpa.JpaSystemException(new RuntimeException(
                    new java.sql.SQLException("deadlock detected", "40P01")));
            case "deadlock-with-fields" -> de.tiktak.grocman.common.error.ConflictException.concurrentWrite(
                    List.of(new de.tiktak.grocman.common.error.FieldViolation("entries[0].version",
                            de.tiktak.grocman.common.error.ErrorCodes.FIELD_CONCURRENT_MODIFICATION)),
                    new org.springframework.dao.CannotAcquireLockException("deadlock found",
                            new java.sql.SQLException("deadlock found", "40001", 1213)));
            case "snapshot-isolation" -> new org.springframework.orm.jpa.JpaSystemException(new RuntimeException(
                    new java.sql.SQLException("Record has changed since last read", "HY000", 1020)));
            case "commit-unknown" -> new org.springframework.dao.PessimisticLockingFailureException("commit",
                    new java.sql.SQLException("statement completion unknown", "40003"));
            default -> new IllegalStateException("not a concurrency failure");
        };
    }

    /** List body: element constraints are reported by method validation (H7). */
    @PostMapping("/batch")
    @AuthenticatedEndpoint
    public int createBatch(@Valid @RequestBody List<TestItemRequest> items) {
        return items.size();
    }

    @PostMapping("/amounts")
    @AuthenticatedEndpoint
    public int amounts(@Valid @RequestBody AmountsRequest request) {
        return request.amounts().size();
    }

    @GetMapping
    @AuthenticatedEndpoint
    @SortableFields({"id", "name", "amount"})
    public PageResponse<TestItemResponse> list(@ParameterObject PageQuery query,
            @RequestParam(required = false) BigDecimal amount) {
        var pageable = Paging.toPageable(query);
        var page = amount == null ? repository.findAll(pageable) : repository.findByAmount(amount, pageable);
        return PageResponse.of(page, TestItemResponse::of);
    }

    @GetMapping("/{id}")
    @AuthenticatedEndpoint
    public TestItemResponse get(@PathVariable long id) {
        return TestItemResponse.of(find(id));
    }

    @PutMapping("/{id}")
    @AuthenticatedEndpoint
    public TestItemResponse rename(@PathVariable long id, @Valid @RequestBody RenameRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        TestItem item = find(id);
        OptimisticLocking.verify(OptimisticLocking.requestedVersion(request.version(), ifMatch), item);
        item.setName(request.name());
        return TestItemResponse.of(repository.saveAndFlush(item));
    }

    /** Business rule (422) with arguments. */
    @PostMapping("/rule")
    @AuthenticatedEndpoint
    public void rule() {
        throw new BusinessRuleException(TEST_RULE, "R1", "test");
    }

    /** A query object with a component named like the path variable (API-C-5). */
    public record BoundQuery(Long id, List<Long> parentId) {
    }

    @GetMapping("/{id}/bound")
    @AuthenticatedEndpoint
    public String bound(@PathVariable long id, @ParameterObject BoundQuery query) {
        return id + " " + query.id() + " " + query.parentId();
    }

    /** Unexpected exception (500). */
    @PostMapping("/crash")
    @AuthenticatedEndpoint
    public void crash() {
        throw new IllegalStateException("secret internal detail");
    }

    /**
     * Constraint on a plain parameter (method validation), required parameter and required header; {@code @Negative}
     * deliberately has no text (generic fallback, L9).
     */
    @GetMapping("/check")
    @AuthenticatedEndpoint
    public int check(@RequestParam @Min(1) int count, @RequestHeader("X-Check") String check,
            @RequestParam(required = false) @Negative Integer delta) {
        return count + check.length() + (delta == null ? 0 : delta);
    }

    private TestItem find(long id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }
}
