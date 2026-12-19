package archfixture.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Session-only rule under the user administration: two violations, three correct methods. */
@RequestMapping("/api/v1/roles/fixture")
public class UserAdministrationEndpoints {

    @PostMapping
    @RequiresPermission(Permission.USER_ADMIN)
    public void writeOpenToTokens() {
        // fixture: violation (a write that tokens may call)
    }

    @GetMapping("/read")
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    public void sessionOnlyRead() {
        // fixture: violation (a read is not session-only)
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    public void sessionOnlyWrite() {
        // fixture: correct
    }

    @GetMapping
    @RequiresPermission(Permission.USER_ADMIN)
    public void read() {
        // fixture: correct
    }

    @RequestMapping(path = "/legacy", method = RequestMethod.GET)
    @RequiresPermission(Permission.USER_ADMIN)
    public void readThroughRequestMapping() {
        // fixture: correct
    }
}
