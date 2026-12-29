package de.tiktak.grocman.notification.api;

import static de.tiktak.grocman.notification.domain.NotificationTestData.ADMIN;
import static de.tiktak.grocman.notification.domain.NotificationTestData.mailServer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.notification.domain.NotificationTestData;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.UserAdministrationService;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManagerFactory;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Who can be chosen to receive mails (W23.2, Q-SEC-5), and what users learn about their own mails (W23.5, FM-N-2). */
@IntegrationTest
@Import(NotificationTestData.class)
class MailRecipientsIT {

    private static final String CHOICES = "/api/v1/notifications/mail-recipients";
    private static final String PREVIEW = "/api/v1/notifications/daily-mail-preview";
    private static final String MINE = "/api/v1/me/notification-mails";
    private static final String RECIPIENTS = "notifications.mailRecipients";
    private static final String UNSUBSCRIBED = "user.unsubscribedNotifications";
    private static final int SMTP_PORT = 2525;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private NotificationTestData data;
    @Autowired
    private TestUsers users;
    @Autowired
    private UserAccountRepository accounts;
    @Autowired
    private UserAdministrationService administration;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    @AfterEach
    void defaults() {
        data.resetSettings();
    }

    private JsonNode read(String path, RequestPostProcessor user) throws Exception {
        return json.readTree(mvc.perform(get(path).with(user)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString());
    }

    private void change(Map<String, Object> settings) throws Exception {
        data.change(settings).andExpect(status().isOk());
    }

    // --- the choices of the setting ------------------------------------------------------------------------------

    private JsonNode choice(long userId) throws Exception {
        return read(CHOICES, ADMIN).valueStream().filter(one -> one.get("id").asLong() == userId).findFirst()
                .orElse(null);
    }

    @Test // W23.2, Q-SEC-5: display name and two flags, neither address nor user name; a deleted user is not there
    void choices_nameEverybodyAndNothingMore() throws Exception {
        long anna = data.createUser("Anna", "anna-choice@example.org", null);
        long cleo = data.createUser("Cleo", null, null);
        long dora = data.createUser("Dora", "dora@example.org", null);
        long gone = data.createUser("Gone", null, null);
        data.deactivate(dora);
        change(Map.of(RECIPIENTS, dora + "," + gone));
        administration.delete(gone, accounts.findById(gone).orElseThrow().getVersion());

        assertThat(choice(anna)).hasToString(
                "{\"id\":%d,\"name\":\"Anna\",\"active\":true,\"hasAddress\":true}".formatted(anna));
        assertThat(choice(cleo).get("hasAddress").asBoolean()).isFalse();
        assertThat(choice(dora).get("active").asBoolean()).isFalse();
        assertThat(choice(gone)).isNull();
        assertThat(read(CHOICES, ADMIN).size()).as("complete, so whoever is missing was deleted")
                .isEqualTo((int) accounts.count());
    }

    @Test // W23.2: by name as people sort it, those of one name by number
    void choices_areSortedByName() throws Exception {
        String mark = UUID.randomUUID().toString();
        long second = data.createUser(mark + " ä 2", null, null);
        long third = data.createUser(mark + " B", null, null);
        long fourth = data.createUser(mark + " B", null, null);
        long first = data.createUser(mark + " A 1", null, null);

        assertThat(read(CHOICES, ADMIN).valueStream().filter(one -> one.get("name").asString().startsWith(mark))
                .map(one -> one.get("id").asLong())).containsExactly(first, second, third, fourth);
    }

    @Test // Q-NF-1
    void choices_needNoStatementPerUser() throws Exception {
        long before = statementsOfChoices();
        for (int user = 0; user < 5; user++) {
            data.createUser("Many", null, null);
        }
        assertThat(statementsOfChoices()).isEqualTo(before).isPositive();
    }

    private long statementsOfChoices() throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            read(CHOICES, ADMIN);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @ParameterizedTest // Q-SEC-5, W23.2: who may change the setting, by session or token, and nobody else
    @ValueSource(strings = {CHOICES, PREVIEW})
    void settingsPage_needsSettingsAdmin(String path) throws Exception {
        Permission[] others = EnumSet.complementOf(EnumSet.of(Permission.SETTINGS_ADMIN)).toArray(Permission[]::new);
        for (RequestPostProcessor user : List.of(TestUsers.withPermissions(others),
                users.tokenWithPermissions(others))) {
            mvc.perform(get(path).with(user)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        read(path, users.loginWithPermissions(Permission.SETTINGS_ADMIN));
        read(path, users.tokenWithPermissions(Permission.SETTINGS_ADMIN));
    }

    // --- "am I a recipient?" ---------------------------------------------------------------------------------------

    /** The obstacle per event, or "mailed". */
    private Map<String, String> reach(long userId) throws Exception {
        Map<String, String> reach = new LinkedHashMap<>();
        read(MINE, NotificationTestData.as(userId)).forEach(one -> {
            assertThat(one.get("mailed").asBoolean()).isEqualTo(!one.has("obstacle"));
            reach.put(one.get("type").asString(), one.has("obstacle") ? one.get("obstacle").asString() : "mailed");
        });
        return reach;
    }

    private void assertAll(long userId, String obstacle) throws Exception {
        assertThat(reach(userId)).hasSize(5).allSatisfy((_, found) -> assertThat(found).isEqualTo(obstacle));
    }

    @Test // W23.5, FM-N-2: per event whether a mail comes, and else why
    void reach_namesTheObstacleOfEachEvent() throws Exception {
        long anna = data.createUser("Anna", "anna@example.org", null);
        long cleo = data.createUser("Cleo", null, null);
        long invalid = data.createUser("Jörg", "jörg@example.org", null);
        long dora = data.createUser("Dora", "dora@example.org", null);
        assertAll(anna, "NOT_A_RECIPIENT");

        change(Map.of(RECIPIENTS, anna + "," + cleo + "," + invalid + "," + dora));
        data.deactivate(dora);
        assertAll(cleo, "ADDRESS_MISSING");
        assertAll(dora, "USER_INACTIVE");
        assertAll(999_999_999, "USER_INACTIVE");
        assertThat(reach(anna)).containsEntry("EXPIRED", "NO_MAIL_SERVER")
                .containsEntry("BELOW_MIN", "EVENT_NOT_MAILED");

        change(mailServer(SMTP_PORT, false));
        data.changeOwn(anna, Map.of(UNSUBSCRIBED, List.of("EXPIRED", "BELOW_MIN"))).andExpect(status().isOk());

        assertThat(reach(anna)).containsExactly(Map.entry("TO_CHILL", "mailed"), Map.entry("EXPIRING", "mailed"),
                Map.entry("EXPIRED", "UNSUBSCRIBED"), Map.entry("BELOW_MIN", "EVENT_NOT_MAILED"),
                Map.entry("UNMAPPED_INGREDIENTS", "EVENT_NOT_MAILED"));
        assertThat(reach(invalid)).containsEntry("EXPIRED", "ADDRESS_INVALID");
    }

    @Test // W23.5, Q-SEC-5: everybody signed in, whatever they may do, also with a token of the app
    void reach_isForEverySignedInUser() throws Exception {
        mvc.perform(get(MINE)).andExpect(status().isUnauthorized());
        for (RequestPostProcessor user : List.of(users.loginWithPermissions(Permission.RECIPE_READ),
                users.tokenWithPermissions(Permission.RECIPE_READ))) {
            assertThat(read(MINE, user)).hasSize(5)
                    .allSatisfy(one -> assertThat(one.get("obstacle").asString()).isEqualTo("NOT_A_RECIPIENT"));
            mvc.perform(get(CHOICES).with(user)).andExpect(status().isForbidden());
        }
    }
}
