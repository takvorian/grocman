package archfixture.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Session-only rule under the user administration: two violations, three correct methods; the nested classes hold the
 * paths on the method.
 */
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

    /** No class-level mapping, the whole path on the method: one violation, one correct method. */
    public static class PathOnTheMethod {

        @PostMapping("/api/v1/users/fixture")
        @RequiresPermission(Permission.USER_ADMIN)
        public void writeOpenToTokens() {
            // fixture: violation (a write under /api/v1/users that tokens may call)
        }

        @DeleteMapping("/api/v1/users/fixture/{id}")
        @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
        public void sessionOnlyWrite() {
            // fixture: correct
        }
    }

    /** A class prefix outside the user administration plus a method path inside it: one violation, one correct. */
    @RequestMapping("/api/v1")
    public static class PrefixAndMethodPath {

        @PutMapping("roles/fixture")
        @RequiresPermission(Permission.USER_ADMIN)
        public void writeOpenToTokens() {
            // fixture: violation (combined path /api/v1/roles/fixture)
        }

        @PostMapping("/other/fixture")
        @RequiresPermission(Permission.USER_ADMIN)
        public void writeElsewhere() {
            // fixture: correct (not under the user administration)
        }
    }

    /** A class prefix ending with a slash plus a method path starting with one: one violation. */
    @RequestMapping("/api/v1/")
    public static class PrefixWithTrailingSlash {

        @PostMapping("/users")
        @RequiresPermission(Permission.USER_ADMIN)
        public void writeOpenToTokens() {
            // fixture: violation (combined path /api/v1//users is /api/v1/users)
        }
    }
}
