package de.tiktak.grocman.testsupport;

import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoints that break the access rule (Q-SEC-1): the filter chain must deny them at runtime, also where
 * ArchitectureTest does not look (library controllers). {@code @TestComponent}: add it with {@code @Import}.
 */
@TestComponent
@RestController
@RequestMapping("/api/v1/test-unannotated")
public class UnannotatedProbeController {

    @GetMapping("/none")
    public String withoutAccessRule() {
        return "open";
    }

    @GetMapping("/two")
    @RequiresPermission(Permission.STOCK_READ)
    @AuthenticatedEndpoint
    public String withTwoAccessRules() {
        return "open";
    }
}
