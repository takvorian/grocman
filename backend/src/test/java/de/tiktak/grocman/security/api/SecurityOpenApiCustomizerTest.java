package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.testsupport.AccessProbeController;
import de.tiktak.grocman.testsupport.AnyPermissionProbeController;
import io.swagger.v3.oas.models.Operation;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;

/** API-C-11: the OpenAPI description names the required permission, or all of an any-of list. */
class SecurityOpenApiCustomizerTest {

    private final SecurityOpenApiCustomizer customizer = new SecurityOpenApiCustomizer();

    @Test
    void onePermission_isNamedAsString() throws NoSuchMethodException {
        Operation operation = customizer.customize(new Operation(), new HandlerMethod(new AccessProbeController(),
                AccessProbeController.class.getMethod("readStock")));

        assertThat(operation.getExtensions())
                .containsEntry(SecurityOpenApiCustomizer.ACCESS_EXTENSION, SecurityOpenApiCustomizer.ACCESS_PERMISSION)
                .containsEntry(SecurityOpenApiCustomizer.PERMISSION_EXTENSION, "STOCK_READ")
                .doesNotContainKey(SecurityOpenApiCustomizer.ANY_PERMISSION_EXTENSION);
    }

    @Test
    void severalPermissions_areListedAsAnyOf() throws NoSuchMethodException {
        Operation operation = customizer.customize(new Operation(), new HandlerMethod(
                new AnyPermissionProbeController(),
                AnyPermissionProbeController.class.getMethod("writeRecipeOrMasterData")));

        assertThat(operation.getExtensions())
                .containsEntry(SecurityOpenApiCustomizer.ACCESS_EXTENSION, SecurityOpenApiCustomizer.ACCESS_PERMISSION)
                .containsEntry(SecurityOpenApiCustomizer.ANY_PERMISSION_EXTENSION,
                        List.of("RECIPE_WRITE", "MASTERDATA_WRITE"))
                .doesNotContainKey(SecurityOpenApiCustomizer.PERMISSION_EXTENSION);
    }
}
