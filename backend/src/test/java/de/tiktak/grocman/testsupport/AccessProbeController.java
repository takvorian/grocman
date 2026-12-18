package de.tiktak.grocman.testsupport;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import de.tiktak.grocman.security.domain.RequiresPermission;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoints that prove the access annotations take effect (Q-SEC-1, API-C-11). {@code @TestComponent}: add
 * it with {@code @Import(AccessProbeController.class)}.
 */
@TestComponent
@RestController
@RequestMapping("/api/v1/test-access")
public class AccessProbeController {

    public static final String OK = "ok";

    @GetMapping("/stock")
    @RequiresPermission(Permission.STOCK_READ)
    public String readStock() {
        return OK;
    }

    @PostMapping("/stock")
    @RequiresPermission(Permission.STOCK_BOOK)
    public String bookStock() {
        return OK;
    }

    @GetMapping("/public")
    @PublicEndpoint
    public String readPublic() {
        return OK;
    }

    @PostMapping("/public")
    @PublicEndpoint
    public String writePublic() {
        return OK;
    }
}
