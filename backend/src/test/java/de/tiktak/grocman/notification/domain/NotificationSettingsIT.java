package de.tiktak.grocman.notification.domain;

import static de.tiktak.grocman.notification.domain.NotificationTestData.ADMIN;
import static de.tiktak.grocman.notification.domain.NotificationTestData.mailServer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.UserContact;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;

/** FM-SET "Benachrichtigungen", FM-N-2, Q-SEC-9: the settings through the API, and who receives mails by them. */
@IntegrationTest
@Import(NotificationTestData.class)
class NotificationSettingsIT {

    private static final String SETTINGS = "/api/v1/settings";
    private static final String MY_SETTINGS = "/api/v1/me/settings";
    private static final String HOST = "notifications.smtpHost";
    private static final String PORT = "notifications.smtpPort";
    private static final String SECURITY = "notifications.smtpSecurity";
    private static final String PASSWORD = "notifications.smtpPassword";
    private static final String RECIPIENTS = "notifications.mailRecipients";
    private static final String UNSUBSCRIBED = "user.unsubscribedNotifications";
    private static final int SMTP_PORT = 2525;

    @Autowired
    private NotificationTestData data;

    @Autowired
    private NotificationRecipients recipients;

    @Autowired
    private NotificationSettings definitions;

    @Autowired
    private SettingsService settings;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    @AfterEach
    void defaults() {
        data.resetSettings();
    }

    @Test // FM-SET, W23.2: shown by the settings page with type and default
    void settings_areListedWithTheirDefaults() throws Exception {
        Map<String, JsonNode> listed = data.read(SETTINGS, ADMIN);

        Map<String, String> shown = new LinkedHashMap<>();
        listed.forEach((key, entry) -> {
            if (key.startsWith("notifications.")) {
                shown.put(key, entry.get("type").asString() + " " + entry.get("defaultValue"));
            }
        });
        assertThat(shown).containsOnly(
                Map.entry(HOST, "TEXT \"\""), Map.entry(PORT, "INTEGER 587"),
                Map.entry(SECURITY, "ENUM \"STARTTLS\""),
                Map.entry("notifications.smtpUsername", "TEXT \"\""), Map.entry(PASSWORD, "SECRET null"),
                Map.entry("notifications.senderAddress", "TEXT \"\""),
                Map.entry("notifications.senderName", "TEXT \"GrocMan\""),
                Map.entry("notifications.toChillChannels", "ENUM_SET [\"UI\",\"EMAIL\",\"APP\"]"),
                Map.entry("notifications.expiringChannels", "ENUM_SET [\"UI\",\"EMAIL\",\"APP\"]"),
                Map.entry("notifications.expiredChannels", "ENUM_SET [\"UI\",\"EMAIL\"]"),
                Map.entry("notifications.belowMinChannels", "ENUM_SET [\"UI\"]"),
                Map.entry("notifications.unmappedIngredientsChannels", "ENUM_SET [\"UI\"]"),
                Map.entry("notifications.dailyMailTime", "TIME_OF_DAY \"07:00\""),
                Map.entry("notifications.toChillAtOnce", "BOOLEAN true"), Map.entry(RECIPIENTS, "TEXT \"\""));
        assertThat(data.read(SETTINGS, TestUsers.withPermissions(Permission.STOCK_READ)).keySet())
                .noneMatch(key -> key.startsWith("notifications."));
    }

    /** Q-SEC-9, D56 b, W23.4: named in both answers. Besides the password only the key of Grocy (W26.2) is bound. */
    @Test
    void boundSecret_namesItsDestinations() throws Exception {
        String changed = data.change(Map.of("notifications.senderName", "Pantry")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        for (Map<String, JsonNode> listed : List.of(data.read(SETTINGS, ADMIN), NotificationTestData.byKey(changed))) {
            assertThat(listed.get(PASSWORD).get("destinationKeys")).extracting(JsonNode::asString)
                    .containsExactly(HOST, PORT, SECURITY);
            assertThat(listed).allSatisfy((key, entry) ->
                    assertThat(entry.has("destinationKeys")).as(key)
                            .isEqualTo(Set.of(PASSWORD, "import.grocyApiKey").contains(key)));
        }
        assertThat(data.read(MY_SETTINGS, ADMIN).values()).isNotEmpty()
                .noneMatch(entry -> entry.has("destinationKeys"));
    }

    @ParameterizedTest // FM-SET: refused at the field, in the language of the request
    @CsvSource(quoteCharacter = '"', value = {
        "notifications.smtpHost, smtp.example.org:587, HOST_NAME_INVALID",
        "notifications.smtpHost, http://smtp.example.org, HOST_NAME_INVALID",
        "notifications.senderAddress, GrocMan <grocman@example.org>, EMAIL",
        "notifications.smtpHost, a..b, HOST_NAME_INVALID",
        "notifications.smtpHost, :::, HOST_NAME_INVALID",
        "notifications.senderAddress, a..b@example.org, EMAIL",
        "notifications.senderAddress, \"a@example.org\nBcc: b@example.org\", EMAIL",
        "notifications.senderName, \"GrocMan\nBcc: b@example.org\", TEXT_INVALID_CHARACTER",
        "notifications.smtpUsername, \"a\nb\", TEXT_INVALID_CHARACTER",
        "notifications.smtpSecurity, SSL, VALUE_NOT_ALLOWED",
        "notifications.mailRecipients, anna, ID_LIST_INVALID"})
    void invalidValues(String key, String value, String code) throws Exception {
        data.change(Map.of(key, value)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("settings[0].value"))
                .andExpect(jsonPath("$.errors[0].code").value(code));
    }

    @ParameterizedTest // FM-SET
    @CsvSource({"0, 400", "1, 200", "65535, 200", "65536, 400"})
    void port_limits(int port, int status) throws Exception {
        data.change(Map.of(PORT, port)).andExpect(status().is(status));
    }

    @Test // Q-SEC-9: a stored password does not follow the settings to another server
    void storedPassword_staysWithItsServer() throws Exception {
        data.change(mailServer(SMTP_PORT, true)).andExpect(status().isOk());

        for (Map<String, Object> change : List.<Map<String, Object>>of(Map.of(HOST, "evil.example.org"),
                Map.of(PORT, SMTP_PORT + 1), withPassword(HOST, "evil.example.org", NotificationTestData.NO_VALUE),
                Map.of(SECURITY, "TLS"), Collections.singletonMap(HOST, null))) {
            data.change(change).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("settings[0].value"))
                    .andExpect(jsonPath("$.errors[0].code").value("STORED_SECRET_BOUND"));
        }
        assertThat(settings.value(definitions.smtpHost())).isEqualTo("127.0.0.1");

        // the same value again and every other setting are no change of the server
        data.change(Map.of(HOST, "127.0.0.1", "notifications.senderName", "Pantry")).andExpect(status().isOk());
        // together with the password, entered again or deleted
        data.change(Map.of(HOST, "smtp.example.org", PASSWORD, "another")).andExpect(status().isOk());
        assertThat(settings.secret(definitions.smtpPassword())).contains("another");
        data.change(withPassword(HOST, "other.example.org", null)).andExpect(status().isOk());
        data.change(Map.of(HOST, "third.example.org")).andExpect(status().isOk());
        assertThat(settings.value(definitions.smtpHost())).isEqualTo("third.example.org");
    }

    @Test // Q-SEC-9, API-C-6: a change of the server also changes the version of the password, and answers it
    void changeOfTheServer_raisesTheVersionOfThePassword() throws Exception {
        assertThat(passwordVersion()).isNull();
        for (int version = 0; version < 3; version++) {
            data.change(Map.of(HOST, "smtp" + version + ".example.org")).andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.key == '" + PASSWORD + "')].version").value(version))
                    .andExpect(jsonPath("$[?(@.key == '" + PASSWORD + "')].stored").value(false));
            assertThat(passwordVersion()).isEqualTo(version);
        }
        data.change(Map.of(HOST, "smtp2.example.org", "notifications.senderName", "x")).andExpect(status().isOk());
        assertThat(passwordVersion()).isEqualTo(2);
        data.change(withPassword(HOST, "smtp3.example.org", null)).andExpect(status().isOk());
        assertThat(passwordVersion()).isEqualTo(3);
        data.change(withPassword(HOST, "smtp4.example.org", "new")).andExpect(status().isOk());
        assertThat(passwordVersion()).isEqualTo(4);
    }

    /** Whether the row of the password exists before the race, and whether the host entry comes with a deletion. */
    @ParameterizedTest // Q-SEC-9: a password stored at the same moment does not follow the server either
    @CsvSource({"false, false, false", "false, false, true", "false, true, false", "false, true, true",
        "true, false, false", "true, false, true", "true, true, false", "true, true, true"})
    void passwordAndServer_changedAtOnce(boolean rowExists, boolean deletion, boolean passwordFirst)
            throws Exception {
        data.change(Map.of("notifications.senderName", "x")).andExpect(status().isOk());
        if (rowExists) {
            data.change(Map.of(HOST, "smtp.example.org")).andExpect(status().isOk());
        }
        String before = settings.value(definitions.smtpHost());
        Map<String, Object> server = deletion ? withPassword(HOST, "other.example.org", null)
                : Map.of(HOST, "other.example.org");
        List<Integer> answers = new CopyOnWriteArrayList<>();
        Runnable password = () -> answers.add(statusOf(Map.of(PASSWORD, "for the server of before")));
        Runnable host = () -> answers.add(statusOf(server));

        HeldTransactions.defaultIsolation(transactions).race(passwordFirst ? password : host,
                passwordFirst ? host : password);

        assertThat(answers).containsExactlyInAnyOrder(200, 409);
        assertThat(settings.value(definitions.smtpHost())).isEqualTo(passwordFirst ? before : "other.example.org");
        assertThat(settings.secret(definitions.smtpPassword()).isPresent()).isEqualTo(passwordFirst);
    }

    private int statusOf(Map<String, Object> values) {
        try {
            return data.change(values).andReturn().getResponse().getStatus();
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private Integer passwordVersion() throws Exception {
        JsonNode version = data.read(SETTINGS, ADMIN).get(PASSWORD).get("version");
        return version == null ? null : version.asInt();
    }

    private static Map<String, Object> withPassword(String key, Object value, Object password) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(key, value);
        values.put(PASSWORD, password);
        return values;
    }

    @Test // FM-N-2: as many statements for many users as for few
    void mailRecipients_areFoundTogether() throws Exception {
        long few = statementsForRecipients(2);
        assertThat(statementsForRecipients(12)).isEqualTo(few).isPositive();
    }

    private long statementsForRecipients(int count) throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int user = 0; user < count; user++) {
            ids.add(data.createUser("Many", "many@example.org", null));
        }
        data.change(Map.of(RECIPIENTS, ids.stream().map(String::valueOf).collect(Collectors.joining(","))))
                .andExpect(status().isOk());
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            assertThat(recipients.mailRecipients(NotificationType.EXPIRED)).hasSize(count);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test // FM-N-2
    void channels_areSwitchedPerEvent() throws Exception {
        assertThat(recipients.isEnabled(NotificationType.EXPIRED, NotificationChannel.EMAIL)).isTrue();
        assertThat(recipients.isEnabled(NotificationType.EXPIRED, NotificationChannel.APP)).isFalse();

        data.change(Map.of("notifications.expiredChannels", List.of("APP"), "notifications.belowMinChannels",
                List.of())).andExpect(status().isOk());

        assertThat(recipients.isEnabled(NotificationType.EXPIRED, NotificationChannel.EMAIL)).isFalse();
        assertThat(recipients.isEnabled(NotificationType.EXPIRED, NotificationChannel.APP)).isTrue();
        assertThat(NotificationChannel.values())
                .noneMatch(channel -> recipients.isEnabled(NotificationType.BELOW_MIN, channel));
    }

    @Test // FM-N-2: marked, active, with an address, not unsubscribed, and the event uses mails
    void mailRecipients_byTheirState() throws Exception {
        long anna = data.createUser("Anna", "anna@example.org", "de");
        long ben = data.createUser("Ben", "ben@example.org", null);
        long withoutAddress = data.createUser("Cleo", null, null);
        long inactive = data.createUser("Dora", "dora@example.org", null);
        data.deactivate(inactive);
        data.createUser("Not marked", "emil@example.org", null);
        assertThat(recipients.mailRecipients(NotificationType.EXPIRING)).isEmpty();

        String marked = ben + ", " + anna + "," + withoutAddress + "," + inactive + ",999999999999";
        data.change(Map.of(RECIPIENTS, marked)).andExpect(status().isOk());

        assertThat(recipients.mailRecipients(NotificationType.EXPIRING)).containsExactly(
                new UserContact(anna, "Anna", "anna@example.org", "de", true),
                new UserContact(ben, "Ben", "ben@example.org", null, true));
        assertThat(recipients.mailRecipients(NotificationType.BELOW_MIN)).isEmpty(); // no mails by default

        data.changeOwn(anna, Map.of(UNSUBSCRIBED, List.of("EXPIRING", "BELOW_MIN"))).andExpect(status().isOk());

        assertThat(recipients.mailRecipients(NotificationType.EXPIRING)).extracting(UserContact::id)
                .containsExactly(ben);
        assertThat(recipients.mailRecipients(NotificationType.TO_CHILL)).extracting(UserContact::id)
                .containsExactly(anna, ben);
        assertThat(recipients.hasUnsubscribed(anna, NotificationType.BELOW_MIN)).isTrue();
        assertThat(recipients.hasUnsubscribed(ben, NotificationType.BELOW_MIN)).isFalse();
    }

    @Test // FM-N-2, W23.5: everybody unsubscribes for themselves, without any permission
    void unsubscribing_isAnOwnSetting() throws Exception {
        long anna = data.createUser("Anna", "anna@example.org", null);
        long ben = data.createUser("Ben", "ben@example.org", null);
        JsonNode before = data.read(MY_SETTINGS, NotificationTestData.as(anna)).get(UNSUBSCRIBED);
        assertThat(before.get("type").asString()).isEqualTo("ENUM_SET");
        assertThat(before.get("enumName").asString()).isEqualTo("NotificationType");
        assertThat(before.get("defaultValue")).isEmpty();
        assertThat(before.get("allowedValues")).extracting(JsonNode::asString).containsExactly("TO_CHILL",
                "EXPIRING", "EXPIRED", "BELOW_MIN", "UNMAPPED_INGREDIENTS");

        data.changeOwn(anna, Map.of(UNSUBSCRIBED, List.of("EXPIRED"))).andExpect(status().isOk());

        assertThat(data.read(MY_SETTINGS, NotificationTestData.as(anna)).get(UNSUBSCRIBED).get("value"))
                .extracting(JsonNode::asString).containsExactly("EXPIRED");
        assertThat(data.read(MY_SETTINGS, NotificationTestData.as(ben)).get(UNSUBSCRIBED).has("value")).isFalse();
        data.changeOwn(anna, Map.of(UNSUBSCRIBED, List.of("NOTHING"))).andExpect(status().isBadRequest());
    }
}
