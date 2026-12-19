package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.security.persistence.AccessTokenRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.CannotCreateTransactionException;

/** Bearer authentication when recording "last used" fails (Q-SEC-3): the request is always served. */
@ExtendWith(OutputCaptureExtension.class)
class AccessTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");
    private static final long TOKEN_ID = 7L;
    private static final long USER_ID = 3L;

    private final AccessTokenRepository tokens = mock(AccessTokenRepository.class);
    private final AccessTokenUseRecorder recorder = mock(AccessTokenUseRecorder.class);
    private final UserAccountService accounts = mock(UserAccountService.class);
    private final AccessTokenService service = new AccessTokenService(tokens, recorder, mock(CredentialService.class),
            accounts, Clock.fixed(NOW, ZoneOffset.UTC));
    private final String secret = AccessTokenSecrets.generate();

    @BeforeEach
    void storeToken() throws ReflectiveOperationException {
        AccessToken token = new AccessToken(USER_ID, "Phone", AccessTokenSecrets.hash(secret), null);
        Field id = BaseEntity.class.getDeclaredField("id");
        id.setAccessible(true);
        id.set(token, TOKEN_ID);
        when(tokens.findByTokenHash(AccessTokenSecrets.hash(secret))).thenReturn(Optional.of(token));
        when(accounts.findActiveUser(USER_ID)).thenReturn(Optional.of(
                new AuthenticatedUser(USER_ID, "anna", Set.of(Permission.STOCK_READ), false)));
    }

    @Test // Q-SEC-3: a concurrent request recorded the use first: expected, served, not logged above DEBUG
    void concurrentRecording_isIgnored(CapturedOutput output) {
        doThrow(new ObjectOptimisticLockingFailureException(AccessToken.class, TOKEN_ID))
                .when(recorder).recordUse(anyLong(), any());

        assertThat(service.authenticate(secret)).hasValueSatisfying(authentication -> {
            assertThat(authentication.getTokenId()).isEqualTo(TOKEN_ID);
            assertThat(authentication.getPrincipal().id()).isEqualTo(USER_ID);
        });
        assertThat(output).doesNotContain("WARN");
    }

    @Test // Q-SEC-3: the database refuses the write: logged at WARN without the token, the request is served
    void failedRecording_doesNotFailTheRequest(CapturedOutput output) {
        doThrow(new DataAccessResourceFailureException("read-only")).when(recorder).recordUse(anyLong(), any());
        assertThat(service.authenticate(secret)).isPresent();

        doThrow(new CannotCreateTransactionException("no connection")).when(recorder).recordUse(anyLong(), any());
        assertThat(service.authenticate(secret)).isPresent();

        assertThat(output).contains("Could not record the last use of access token " + TOKEN_ID)
                .doesNotContain(secret).doesNotContain(AccessTokenSecrets.hash(secret));
    }

    @Test // Q-SEC-3: a malformed token is rejected without a database lookup
    void malformedToken_isRejectedWithoutLookup() {
        assertThat(service.authenticate("junk")).isEmpty();
        assertThat(service.authenticate(secret + "x")).isEmpty();

        verify(tokens, never()).findByTokenHash(anyString());
    }

    @Test // Q-SEC-6: the token of an inactive (or deleted) user does not authenticate and records nothing
    void inactiveUser_isRejected() {
        when(accounts.findActiveUser(USER_ID)).thenReturn(Optional.empty());

        assertThat(service.authenticate(secret)).isEmpty();
        verify(recorder, never()).recordUse(anyLong(), any());
    }
}
