package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** W24.4: the last-administrator check never runs outside a READ_COMMITTED transaction of its own. */
class AdministratorGuardTest {

    @Test
    void withoutTransaction_isRefused() {
        assertThatThrownBy(AdministratorGuard::requireReadCommitted).isInstanceOf(IllegalStateException.class);
    }
}
