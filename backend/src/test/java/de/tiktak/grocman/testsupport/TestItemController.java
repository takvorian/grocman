package de.tiktak.grocman.testsupport;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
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
 */
@TestComponent
@RestController
@RequestMapping("/api/v1/test-items")
public class TestItemController {

    public static final String TEST_RULE = "TEST_RULE";
    private static final Set<String> SORTABLE = Set.of("id", "name");

    private final TestItemRepository repository;

    public TestItemController(TestItemRepository repository) {
        this.repository = repository;
    }

    public record TestItemRequest(@NotBlank @Size(max = 100) String name, @DecimalMin("0") BigDecimal amount,
            LocalDate bestBefore, Instant happenedAt) {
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
    public ResponseEntity<TestItemResponse> create(@Valid @RequestBody TestItemRequest request) {
        TestItem item = repository.saveAndFlush(
                new TestItem(request.name(), request.amount(), request.bestBefore(), request.happenedAt()));
        return ResponseEntity.created(URI.create("/api/v1/test-items/" + item.getId()))
                .body(TestItemResponse.of(item));
    }

    @GetMapping
    public PageResponse<TestItemResponse> list(@ParameterObject PageQuery query) {
        return PageResponse.of(repository.findAll(Paging.toPageable(query, SORTABLE)), TestItemResponse::of);
    }

    @GetMapping("/{id}")
    public TestItemResponse get(@PathVariable long id) {
        return TestItemResponse.of(find(id));
    }

    @PutMapping("/{id}")
    public TestItemResponse rename(@PathVariable long id, @Valid @RequestBody RenameRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        TestItem item = find(id);
        OptimisticLocking.verify(OptimisticLocking.requestedVersion(request.version(), ifMatch), item);
        item.setName(request.name());
        return TestItemResponse.of(repository.saveAndFlush(item));
    }

    /** Business rule (422) with arguments. */
    @PostMapping("/rule")
    public void rule() {
        throw new BusinessRuleException(TEST_RULE, "R1", "test");
    }

    /** Unexpected exception (500). */
    @PostMapping("/crash")
    public void crash() {
        throw new IllegalStateException("secret internal detail");
    }

    /** Constraint on a plain parameter (method validation), required parameter and required header. */
    @GetMapping("/check")
    public int check(@RequestParam @Min(1) int count, @RequestHeader("X-Check") String check) {
        return count + check.length();
    }

    private TestItem find(long id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }
}
