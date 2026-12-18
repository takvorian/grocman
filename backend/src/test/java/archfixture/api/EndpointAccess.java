package archfixture.api;

import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import de.tiktak.grocman.security.domain.RequiresPermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Endpoint access rules: six violations, four correct methods. */
public class EndpointAccess {

    @GetMapping("/none")
    public void withoutAccessRule() {
        // fixture: violation (no annotation)
    }

    @RequestMapping("/two")
    @RequiresPermission(Permission.STOCK_READ)
    @AuthenticatedEndpoint
    public void withTwoAccessRules() {
        // fixture: violation (two annotations)
    }

    @PostMapping("/public")
    @PublicEndpoint
    public void publicOutsideTheAllowList() {
        // fixture: violation (not on the allow-list)
    }

    @GetMapping("/pending")
    @AuthenticatedEndpoint(allowPendingPasswordChange = true)
    public void callableDuringPasswordChangeOutsideTheAllowList() {
        // fixture: violation (not on the allow-list)
    }

    @GetMapping("/permission")
    @RequiresPermission(Permission.STOCK_READ)
    public void withPermission() {
        // fixture: correct
    }

    @GetMapping("/any-of")
    @RequiresPermission({Permission.STOCK_READ, Permission.SHOPPING_READ})
    public void withAnyOfSeveralPermissions() {
        // fixture: correct
    }

    @GetMapping("/no-permission")
    @RequiresPermission({})
    public void withEmptyPermissionList() {
        // fixture: violation (no permission listed)
    }

    @GetMapping("/duplicate-permission")
    @RequiresPermission({Permission.STOCK_READ, Permission.STOCK_READ})
    public void withDuplicatePermission() {
        // fixture: violation (permission listed twice)
    }

    @GetMapping("/authenticated")
    @AuthenticatedEndpoint
    public void forAnySignedInUser() {
        // fixture: correct
    }

    /** Not a request mapping: needs nothing. */
    public void helper() {
        // fixture: correct
    }
}
