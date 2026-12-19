package archfixture.api;

import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

/** Session-only rule: two violations (session-only outside the allow-list), one correct method. */
public class SessionOnlyEndpoints {

    @PostMapping("/authenticated")
    @AuthenticatedEndpoint(sessionOnly = true)
    public void authenticatedSessionOnly() {
        // fixture: violation (not on the allow-list)
    }

    @PostMapping("/permission")
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    public void permissionSessionOnly() {
        // fixture: violation (not on the allow-list)
    }

    @GetMapping("/plain")
    @RequiresPermission(Permission.USER_ADMIN)
    public void plain() {
        // fixture: correct
    }
}
