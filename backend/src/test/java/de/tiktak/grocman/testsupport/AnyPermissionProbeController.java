package de.tiktak.grocman.testsupport;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoint with several permissions ("any of", Q-SEC-5, API-C-11). {@code @TestComponent}: add it with
 * {@code @Import(AnyPermissionProbeController.class)}.
 */
@TestComponent
@RestController
@RequestMapping("/api/v1/test-access/any-of")
public class AnyPermissionProbeController {

    public static final String OK = "ok";

    @PostMapping
    @RequiresPermission({Permission.RECIPE_WRITE, Permission.MASTERDATA_WRITE})
    public String writeRecipeOrMasterData() {
        return OK;
    }
}
