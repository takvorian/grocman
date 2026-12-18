package archfixture.api;

import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import de.tiktak.grocman.security.domain.RequiresPermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Endpoint access rules: four violations, three correct methods. */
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
