package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

/**
 * API-C-11: every operation names its access rule in a machine-readable way, taken from the annotation of the
 * controller method:
 * <ul>
 *   <li>{@value #ACCESS_EXTENSION}: {@code public}, {@code authenticated} or {@code permission};</li>
 *   <li>{@value #PERMISSION_EXTENSION}: the required permission, when the endpoint requires exactly one;</li>
 *   <li>{@value #ANY_PERMISSION_EXTENSION}: the list of permissions of which any one is enough, when the endpoint
 *       names several;</li>
 *   <li>{@value #PENDING_PASSWORD_CHANGE_EXTENSION}: {@code true} when callable before the forced password change;</li>
 *   <li>{@code security}: session cookie, plus the CSRF header for state-changing methods; public operations need no
 *       session. The token package adds the bearer scheme as alternative requirement.</li>
 * </ul>
 */
@Component
public class SecurityOpenApiCustomizer implements OperationCustomizer, OpenApiCustomizer {

    static final String ACCESS_EXTENSION = "x-access";
    static final String PERMISSION_EXTENSION = "x-required-permission";
    static final String ANY_PERMISSION_EXTENSION = "x-required-any-permission";
    static final String PENDING_PASSWORD_CHANGE_EXTENSION = "x-allowed-during-password-change";
    static final String ACCESS_PUBLIC = "public";
    static final String ACCESS_AUTHENTICATED = "authenticated";
    static final String ACCESS_PERMISSION = "permission";
    static final String SESSION_SCHEME = "sessionCookie";
    static final String CSRF_SCHEME = "csrfHeader";
    private static final Set<PathItem.HttpMethod> SAFE_METHODS = Set.of(PathItem.HttpMethod.GET,
            PathItem.HttpMethod.HEAD, PathItem.HttpMethod.OPTIONS, PathItem.HttpMethod.TRACE);

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        RequiresPermission permission = handlerMethod.getMethodAnnotation(RequiresPermission.class);
        AuthenticatedEndpoint authenticated = handlerMethod.getMethodAnnotation(AuthenticatedEndpoint.class);
        if (permission != null) {
            operation.addExtension(ACCESS_EXTENSION, ACCESS_PERMISSION);
            addPermissions(operation, permission.value());
        } else if (authenticated != null) {
            operation.addExtension(ACCESS_EXTENSION, ACCESS_AUTHENTICATED);
            if (authenticated.allowPendingPasswordChange()) {
                operation.addExtension(PENDING_PASSWORD_CHANGE_EXTENSION, Boolean.TRUE);
            }
        } else if (handlerMethod.hasMethodAnnotation(PublicEndpoint.class)) {
            operation.addExtension(ACCESS_EXTENSION, ACCESS_PUBLIC);
        }
        return operation;
    }

    /** One permission as {@value #PERMISSION_EXTENSION}, several as {@value #ANY_PERMISSION_EXTENSION}. */
    private static void addPermissions(Operation operation, Permission[] permissions) {
        if (permissions.length == 1) {
            operation.addExtension(PERMISSION_EXTENSION, permissions[0].name());
        } else {
            operation.addExtension(ANY_PERMISSION_EXTENSION, Arrays.stream(permissions).map(Permission::name).toList());
        }
    }

    @Override
    public void customise(OpenAPI openApi) {
        openApi.getComponents()
                .addSecuritySchemes(SESSION_SCHEME, new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.COOKIE).name(SessionCookies.SESSION_COOKIE)
                        .description("Web session from POST /api/v1/auth/login (Q-SEC-2)."))
                .addSecuritySchemes(CSRF_SCHEME, new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER).name(SessionCookies.CSRF_HEADER)
                        .description("Value of the cookie " + SessionCookies.CSRF_COOKIE
                                + "; required for state-changing requests."));
        openApi.getPaths().values().forEach(path -> path.readOperationsMap()
                .forEach((method, operation) -> operation.setSecurity(requirements(method, operation))));
    }

    private static List<SecurityRequirement> requirements(PathItem.HttpMethod method, Operation operation) {
        boolean safe = SAFE_METHODS.contains(method);
        boolean isPublic = operation.getExtensions() != null
                && ACCESS_PUBLIC.equals(operation.getExtensions().get(ACCESS_EXTENSION));
        if (isPublic) {
            return safe ? List.of() : List.of(new SecurityRequirement().addList(CSRF_SCHEME));
        }
        SecurityRequirement session = new SecurityRequirement().addList(SESSION_SCHEME);
        return List.of(safe ? session : session.addList(CSRF_SCHEME));
    }
}
