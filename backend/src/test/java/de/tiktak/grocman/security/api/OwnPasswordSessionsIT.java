package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.security.domain.PairingService;
import de.tiktak.grocman.security.domain.SessionEndedException;
import de.tiktak.grocman.security.domain.UserAccountService;
import de.tiktak.grocman.security.persistence.PairingCodeRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Q-SEC, D15, D22: the own password change raises the session generation. Every other web session of the user ends
 * at once, the changing session stays signed in, pairing codes cannot survive, access tokens keep working.
 */
@IntegrationTest
class OwnPasswordSessionsIT {

    private static final String ME = "/api/v1/me";
    private static final String PASSWORD = "/api/v1/me/password";
    private static final String PAIRING = "/api/v1/auth/pairing";
    private static final String NEW_PASSWORD = "a-new-long-password";
    private static final int RACES = 10;
    private static final long WAIT_SECONDS = 30;
    /**
     * Lets the changing transaction's read, announced by the latch, reach the database before the pairing commits.
     * It does not decide the outcome of the correct code (a read after the commit deletes the code too); it only
     * gives a read that does not wait for the lock the chance to run before the commit and be caught.
     */
    private static final long GRACE_MILLIS = 200;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TestUsers users;
    @MockitoSpyBean
    private UserAccountRepository userRepository;
    @Autowired
    private PairingCodeRepository pairingCodes;
    @Autowired
    private PairingService pairing;
    @Autowired
    private UserAccountService accounts;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test // D22: other sessions 401 at once, the changing one continues with the new generation; tokens stay (D15)
    void ownPasswordChange_endsOtherSessionsOnly() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession changing = users.login(user.username(), TestUsers.PASSWORD, false);
        TestSession other = users.login(user.username(), TestUsers.PASSWORD, false);
        TestToken token = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        int before = userRepository.findById(user.id()).orElseThrow().getSessionGeneration();

        MockHttpServletResponse response = change(changing).andExpect(status().isNoContent()).andReturn()
                .getResponse();

        TestSession renewed = changing.withSessionId(response.getCookie(TestSession.SESSION_COOKIE).getValue());
        assertThat(userRepository.findById(user.id()).orElseThrow().getSessionGeneration()).isEqualTo(before + 1);
        mvc.perform(get(ME).with(renewed)).andExpect(status().isOk());
        mvc.perform(get(ME).with(other)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).with(token)).andExpect(status().isOk());
    }

    @Test // D22, A01.1: a pairing code created by another session while the password changes never survives
    void pairingRacingTheOwnPasswordChange_leavesNoCode() throws Exception {
        for (int race = 0; race < RACES; race++) {
            CreatedUser user = users.createUser(false);
            TestSession changing = users.login(user.username(), TestUsers.PASSWORD, false);
            TestSession other = users.login(user.username(), TestUsers.PASSWORD, false);
            CountDownLatch start = new CountDownLatch(1);
            try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
                Future<Integer> pairing = executor.submit(() -> {
                    start.await();
                    return mvc.perform(post(PAIRING).with(other)).andReturn().getResponse().getStatus();
                });
                Future<Integer> passwordChange = executor.submit(() -> {
                    start.await();
                    return change(changing).andReturn().getResponse().getStatus();
                });
                start.countDown();
                assertThat(passwordChange.get()).as("password change").isEqualTo(204);
                assertThat(pairing.get()).as("pairing code").isIn(200, 401);
            }
            assertThat(pairingCodes.findAll()).noneMatch(code -> code.getUserAccountId() == user.id());
            mvc.perform(get(ME).with(other)).andExpect(status().isUnauthorized());
        }
    }

    @Test // D22: after the change, a pairing request with the old generation is refused, although its session row exists
    void pairingWithTheOldGeneration_isRefusedAfterTheChange() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession changing = users.login(user.username(), TestUsers.PASSWORD, false);
        int oldGeneration = userRepository.findById(user.id()).orElseThrow().getSessionGeneration();

        change(changing).andExpect(status().isNoContent());

        assertThatThrownBy(() -> pairing.create(user.id(), oldGeneration)).isInstanceOf(SessionEndedException.class);
        assertThat(pairingCodes.findAll()).noneMatch(code -> code.getUserAccountId() == user.id());
    }

    @Test // D22, A01.1: the change waits for the user-row lock of a pairing in progress and then deletes its code
    void passwordChangeWaitingForAPairingInProgress_deletesItsCode() throws Exception {
        CreatedUser user = users.createUser(false);
        int generation = userRepository.findById(user.id()).orElseThrow().getSessionGeneration();
        CountDownLatch pairingHoldsTheLock = new CountDownLatch(1);
        CountDownLatch releasePairing = new CountDownLatch(1);
        AtomicReference<Thread> changingThread = new AtomicReference<>();
        CountDownLatch changeReadsTheUser = announceTheReadInsideTheTransactionOf(changingThread);
        TransactionTemplate readCommitted = new TransactionTemplate(transactionManager);
        readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> pairingInProgress = executor.submit(() -> readCommitted.executeWithoutResult(status -> {
                pairing.create(user.id(), generation);
                pairingHoldsTheLock.countDown();
                awaitQuietly(releasePairing);
            }));
            assertThat(pairingHoldsTheLock.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
            Future<?> passwordChange = executor.submit(() -> {
                changingThread.set(Thread.currentThread());
                accounts.changeOwnPassword(user.id(), TestUsers.PASSWORD, NEW_PASSWORD);
            });
            assertThat(changeReadsTheUser.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(GRACE_MILLIS);
            releasePairing.countDown();
            pairingInProgress.get(WAIT_SECONDS, TimeUnit.SECONDS);
            passwordChange.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }

        assertThat(pairingCodes.findAll()).as("the code of the pairing that held the lock")
                .noneMatch(code -> code.getUserAccountId() == user.id());
    }

    /**
     * Counts down right before the changing thread reads its user inside its transaction, whether it locks the row
     * ({@code findForUpdateById}) or not ({@code findById}), so that a read without the lock is caught as well.
     */
    private CountDownLatch announceTheReadInsideTheTransactionOf(AtomicReference<Thread> changingThread) {
        CountDownLatch latch = new CountDownLatch(1);
        // the repository is a JDK proxy: its spy reaches the real repository through its default answer
        Answer<?> real = mockingDetails(userRepository).getMockCreationSettings().getDefaultAnswer();
        Answer<Object> announce = invocation -> {
            if (Thread.currentThread() == changingThread.get()
                    && TransactionSynchronizationManager.isActualTransactionActive()) {
                latch.countDown();
            }
            return real.answer(invocation);
        };
        doAnswer(announce).when(userRepository).findForUpdateById(anyLong());
        doAnswer(announce).when(userRepository).findById(anyLong());
        return latch;
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            assertThat(latch.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private ResultActions change(TestSession session) throws Exception {
        return mvc.perform(put(PASSWORD).with(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + TestUsers.PASSWORD + "\",\"newPassword\":\"" + NEW_PASSWORD
                        + "\"}"));
    }
}
