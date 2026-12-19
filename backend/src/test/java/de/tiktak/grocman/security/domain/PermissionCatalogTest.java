package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** W24.3, D3, Q-SEC-5: every permission belongs to exactly one area and kind of the permission matrix. */
class PermissionCatalogTest {

    @Test
    void everyPermission_hasAreaAndKind() {
        assertThat(Permission.values()).allSatisfy(permission -> assertThat(
                PermissionArea.of(permission).name() + "_" + PermissionKind.of(permission).name())
                .isEqualTo(permission.name()));
    }

    @Test
    void everyArea_hasAPermission() {
        assertThat(PermissionArea.values()).allSatisfy(area -> assertThat(Arrays.stream(Permission.values())
                .anyMatch(permission -> PermissionArea.of(permission) == area)).as(area.name()).isTrue());
    }

    @Test
    void examples() {
        assertThat(PermissionArea.of(Permission.MASTERDATA_WRITE)).isEqualTo(PermissionArea.MASTERDATA);
        assertThat(PermissionKind.of(Permission.STOCK_REVERSE)).isEqualTo(PermissionKind.REVERSE);
        assertThat(PermissionArea.of(Permission.USER_ADMIN)).isEqualTo(PermissionArea.USER);
        assertThat(PermissionKind.of(Permission.SETTINGS_ADMIN)).isEqualTo(PermissionKind.ADMIN);
    }
}
