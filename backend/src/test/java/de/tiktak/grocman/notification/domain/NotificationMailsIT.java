package de.tiktak.grocman.notification.domain;

import static de.tiktak.grocman.notification.domain.NotificationFixture.TODAY;
import static de.tiktak.grocman.notification.domain.NotificationTestData.mailServer;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static org.assertj.core.api.Assertions.assertThat;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import de.tiktak.grocman.notification.persistence.NotificationMailRepository;
import de.tiktak.grocman.notification.persistence.NotificationReadRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.security.domain.UserAdministrationService;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import jakarta.mail.Message;
import jakarta.mail.internet.MimeMessage;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** The mails about notifications (FM-N-2, FM-N-4, D56 h), sent to mail servers inside this JVM. */
@IntegrationTest
@Import({MutableClockConfiguration.class, NotificationTestData.class, NotificationFixture.class})
@ExtendWith(OutputCaptureExtension.class)
class NotificationMailsIT {

    private static final String TIME_ZONE = "general.timeZone";
    private static final String DAILY_TIME = "notifications.dailyMailTime";
    private static final String AT_ONCE = "notifications.toChillAtOnce";
    private static final String RECIPIENTS = "notifications.mailRecipients";
    /** 07:00 of {@link NotificationFixture#TODAY} in Berlin, the default time. */
    private static final Instant SEVEN = Instant.parse("2026-03-11T06:00:00Z");
    private static final Duration DAY = Duration.ofDays(1);
    private static final Duration HOUR = Duration.ofHours(1);

    @Autowired
    private NotificationFixture fixture;
    @Autowired
    private NotificationTestData data;
    @Autowired
    private NotificationMails mails;
    @Autowired
    private NotificationRepository notifications;
    @Autowired
    private NotificationMailRepository mailRows;
    @Autowired
    private NotificationReadRepository reads;
    @Autowired
    private NotificationCleanUp cleanUp;
    @Autowired
    private UserAdministrationService administration;
    @Autowired
    private UserAccountRepository users;

    private StockClient stock;
    private GreenMail mailbox;
    private long anna;
    private long ben;

    @BeforeEach
    void setUp() throws Exception {
        data.resetSettings();
        stock = fixture.stock();
        fixture.reset();
        mailbox = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));
        mailbox.start();
        anna = data.createUser("Anna", "anna@example.org", "en");
        ben = data.createUser("Ben", "ben@example.org", "de");
        change(mailServer(mailbox.getSmtp().getPort(), false));
        change(body(RECIPIENTS, anna + "," + ben, AT_ONCE, false));
        fixture.at(SEVEN.minusSeconds(1));
    }

    @AfterEach
    void restore() throws Exception {
        mailbox.stop();
        data.resetSettings();
        change(body(TIME_ZONE, null));
        fixture.reset();
    }

    private void change(Map<String, Object> settings) throws Exception {
        assertThat(data.change(settings).andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    private void runAt(Instant time) {
        fixture.at(time);
        mails.run();
    }

    /** The mails received so far, by address, in no particular order. */
    private List<String> received() throws Exception {
        List<String> received = new ArrayList<>();
        for (MimeMessage mail : mailbox.getReceivedMessages()) {
            received.add(mail.getRecipients(Message.RecipientType.TO)[0].toString().replaceAll(".*<|>", ""));
        }
        return received;
    }

    private MimeMessage mailTo(String address) throws Exception {
        MimeMessage found = null;
        for (MimeMessage mail : mailbox.getReceivedMessages()) {
            if (mail.getRecipients(Message.RecipientType.TO)[0].toString().contains(address)) {
                found = mail;
            }
        }
        return found;
    }

    private String textTo(String address) throws Exception {
        return ((String) mailTo(address).getContent()).replace("\r\n", "\n").strip();
    }

    private JsonNode expiring() throws Exception {
        JsonNode product = stock.product();
        fixture.buy(product, 1, "dueDate", TODAY.plusDays(3).toString());
        return product;
    }

    // --- the collected mail --------------------------------------------------------------------------------------

    @Test // FM-N-2, FM-N-4, Q-I18N-3: one mail each, grouped by event, numbers and dates in the reader's language
    void collectedMail_namesEverythingInTheLanguageOfItsRecipient() throws Exception {
        change(Map.of("notifications.belowMinChannels", List.of("EMAIL")));
        JsonNode milk = stock.product("name", StockClient.unique("Milk"), "minStockAmount", 2.5);
        JsonNode entry = fixture.buy(milk, 1, "dueDate", "2026-03-10", "chillFrom", "2026-03-09");
        String name = milk.get("name").asString();
        String place = entry.at("/location/name").asString();

        runAt(SEVEN);

        assertThat(received()).containsExactlyInAnyOrder("anna@example.org", "ben@example.org");
        assertThat(mailTo("anna").getSubject()).isEqualTo("GrocMan: news about your stock");
        assertThat(textTo("anna")).isEqualTo("""
                To chill:
                %1$s: 1 g, %2$s, to chill from Mar 9, 2026

                Expired:
                %1$s: 1 g, %2$s, due date Mar 10, 2026

                Below minimum stock:
                %1$s: 1 g in stock, minimum stock 2.5 g, missing 1.5 g

                You receive this mail because your user is marked as a recipient of notifications. You can \
                unsubscribe from single events in your profile.""".formatted(name, place));
        assertThat(mailTo("ben").getSubject()).isEqualTo("GrocMan: Neues zu Ihrem Bestand");
        assertThat(textTo("ben")).startsWith("""
                Zu kühlen:
                %1$s: 1 g, %2$s, zu kühlen ab 09.03.2026

                Abgelaufen:
                %1$s: 1 g, %2$s, haltbar bis 10.03.2026

                Mindestbestand unterschritten:
                %1$s: 1 g vorhanden, Mindestbestand 2,5 g, es fehlen 1,5 g
                """.formatted(name, place));
        assertThat(fixture.of(milk)).allMatch(one -> SEVEN.equals(one.getMailedAt()));
    }

    @Test // FM-N-2: at the set time, once a day, and the next day only what is new
    void collectedMail_isSentOnceADay() throws Exception {
        JsonNode first = expiring();
        mails.run();
        assertThat(received()).as("one second early").isEmpty();

        runAt(SEVEN);
        JsonNode second = expiring();
        runAt(SEVEN.plus(HOUR));
        assertThat(received()).hasSize(2);

        runAt(SEVEN.plus(DAY));
        assertThat(received()).hasSize(4);
        assertThat(textTo("anna")).contains(second.get("name").asString())
                .doesNotContain(first.get("name").asString());
        runAt(SEVEN.plus(DAY.multipliedBy(2)));
        assertThat(received()).as("nothing new").hasSize(4);
    }

    @Test // FM-N-2: nothing to report, no mail, and what comes up later that day waits for the next one
    void nothingToReport_noMail() throws Exception {
        runAt(SEVEN);
        expiring();
        runAt(SEVEN.plus(HOUR));

        assertThat(received()).isEmpty();
        assertThat(mailRows.count()).isZero();
    }

    @Test // FM-N-2: the application was down at the set time: made up for on the same day, and once only
    void missedTime_isMadeUpFor() throws Exception {
        expiring();

        runAt(SEVEN.plus(HOUR.multipliedBy(14)));
        runAt(SEVEN.plus(HOUR.multipliedBy(15)));

        assertThat(received()).hasSize(2);
    }

    @Test // FM-N-2: another time counts at once, but never brings a second mail on the same day
    void changedTime_countsFromNowOn() throws Exception {
        change(Map.of(DAILY_TIME, "18:00"));
        expiring();
        runAt(SEVEN);
        assertThat(received()).isEmpty();

        change(Map.of(DAILY_TIME, "06:30"));
        mails.run();
        assertThat(received()).hasSize(2);

        change(Map.of(DAILY_TIME, "18:00"));
        expiring();
        runAt(SEVEN.plus(HOUR.multipliedBy(12)));
        assertThat(received()).hasSize(2);
    }

    @ParameterizedTest // FM-N-2, Q-NF-5: 02:30 does not exist on 29 March and exists twice on 25 October
    @CsvSource({"2026-03-29T01:29:59Z, 2026-03-29T01:30:00Z, 2026-03-29T04:00:00Z",
        "2026-10-25T00:29:59Z, 2026-10-25T00:30:00Z, 2026-10-25T01:30:00Z"})
    void daysOfTheClockChange_haveOneMail(Instant before, Instant due, Instant later) throws Exception {
        change(Map.of(DAILY_TIME, "02:30"));
        fixture.at(before);
        expiring(); // long expired in October, which is reported as well
        mails.run();
        assertThat(received()).isEmpty();

        runAt(due);
        assertThat(received()).hasSize(2);
        expiring();
        runAt(later);
        assertThat(received()).hasSize(2);
    }

    @Test // FM-N-2, D56 e: every recipient gets the events of their own; nobody else gets anything
    void subscriptionsAndChannels_decideWhoGetsWhat() throws Exception {
        data.createUser("Carl", "carl@example.org", "en");
        data.changeOwn(anna, Map.of("user.unsubscribedNotifications", List.of("EXPIRING")));
        JsonNode expiring = expiring();
        JsonNode chill = stock.product();
        fixture.buyToChill(chill);

        runAt(SEVEN);

        assertThat(received()).containsExactlyInAnyOrder("anna@example.org", "ben@example.org");
        assertThat(textTo("anna")).contains(chill.get("name").asString())
                .doesNotContain(expiring.get("name").asString());
        assertThat(textTo("ben")).contains(chill.get("name").asString(), expiring.get("name").asString());

        change(Map.of("notifications.expiringChannels", List.of("UI", "APP")));
        expiring();
        runAt(SEVEN.plus(DAY));
        assertThat(received()).as("the event is not mailed at all").hasSize(2);
    }

    @Test // FM-N-2: what is resolved before the mail goes out is not mailed
    void resolvedNotification_isNotMailed() throws Exception {
        JsonNode product = expiring();
        fixture.consume(product, 1);

        runAt(SEVEN);

        assertThat(received()).isEmpty();
        assertThat(fixture.only(product).getMailedAt()).isNull();
    }

    // --- "to chill" at once ----------------------------------------------------------------------------------------

    @Test // FM-N-2, FM-CH-2: soon after it arises, and not again in the collected mail
    void toChillAtOnce_isNotRepeated() throws Exception {
        change(Map.of(AT_ONCE, true));
        fixture.at(SEVEN.minus(HOUR));
        JsonNode product = stock.product();
        fixture.buyToChill(product);
        expiring();
        assertThat(received()).as("no mail in the thread of the booking").isEmpty();

        mails.run();
        mails.run();
        assertThat(received()).hasSize(2);
        assertThat(mailTo("anna").getSubject()).isEqualTo("GrocMan: stock to chill now");
        assertThat(textTo("anna")).contains(product.get("name").asString()).doesNotContain("Expiring");
        assertThat(fixture.only(product).getMailedAt()).isEqualTo(SEVEN.minus(HOUR));

        runAt(SEVEN);
        assertThat(received()).hasSize(4);
        assertThat(textTo("anna")).contains("Expiring").doesNotContain(product.get("name").asString());
    }

    @Test // FM-N-2: switched off, it waits for the collected mail
    void toChillNotAtOnce_waits() throws Exception {
        fixture.buyToChill(stock.product());
        mails.run();
        assertThat(received()).isEmpty();
    }

    // --- failures ----------------------------------------------------------------------------------------------------

    @Test // D56 h, FM-N-2: tried again after 5, 15, 45 and 135 minutes, then given up; the next daily mail names it
    void temporaryFailure_isTriedAgainWithinItsLimit(CapturedOutput output) throws Exception {
        JsonNode product = expiring();
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply("RCPT", "451 come back, secret-reply")) {
            change(body(RECIPIENTS, Long.toString(anna), "notifications.smtpPort", server.port()));
            runAt(SEVEN);
            assertThat(attempts(server)).isEqualTo(1);
            Instant last = SEVEN;
            int attempts = 1;
            for (int minutes : List.of(5, 15, 45, 135)) {
                runAt(last.plusSeconds(minutes * 60L - 1));
                assertThat(attempts(server)).as("before %d minutes", minutes).isEqualTo(attempts);
                last = last.plusSeconds(minutes * 60L);
                runAt(last);
                assertThat(attempts(server)).as("after %d minutes", minutes).isEqualTo(++attempts);
            }
            runAt(last.plus(HOUR.multipliedBy(10)));
            assertThat(attempts(server)).as("given up").isEqualTo(NotificationMail.MAX_ATTEMPTS);
        }
        assertThat(fixture.only(product).getMailedAt()).isNull();
        assertThat(output.getAll()).contains("is given up").doesNotContain("secret-reply", "anna@example.org");

        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        runAt(SEVEN.plus(DAY));
        assertThat(textTo("anna")).contains(product.get("name").asString());
        assertThat(received()).hasSize(1);
    }

    private static long attempts(SmtpTestServer server) {
        return server.commands().stream().filter(command -> command.startsWith("RCPT")).count();
    }

    @Test // D56 h: "to chill" at once that was given up is not tried anew every minute, only once more with the daily mail
    void givenUpMailAtOnce_waitsForTheDailyMail() throws Exception {
        change(body(AT_ONCE, true, RECIPIENTS, Long.toString(anna)));
        Instant start = SEVEN.minus(HOUR.multipliedBy(6));
        fixture.at(start);
        fixture.buyToChill(stock.product());
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply("RCPT", "451 later")) {
            change(Map.of("notifications.smtpPort", server.port()));
            for (int minutes = 0; minutes < 300; minutes += 5) {
                runAt(start.plusSeconds(minutes * 60L));
            }
            assertThat(attempts(server)).isEqualTo(NotificationMail.MAX_ATTEMPTS);
        }
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        runAt(SEVEN);
        assertThat(received()).hasSize(1);
    }

    @ParameterizedTest // D56 h: refused for good, or perhaps arrived: never sent again, not even with the next daily mail
    @CsvSource({"RCPT, 550 unknown", ".," + SmtpTestServer.HANG_UP})
    void finalOrUnclearFailure_isNeverRepeated(String command, String reply) throws Exception {
        JsonNode product = expiring();
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply(command, reply)) {
            change(body(RECIPIENTS, Long.toString(anna), "notifications.smtpPort", server.port()));
            runAt(SEVEN);
            assertThat(attempts(server)).isEqualTo(1);
            runAt(SEVEN.plus(HOUR));
            runAt(SEVEN.plus(DAY));
            assertThat(attempts(server)).isEqualTo(1);
        }
        assertThat(fixture.only(product).getMailedAt()).isNull();
    }

    @Test // FM-N-2, D56 h: one recipient fails for now, the other is served; the retry goes to the first one only
    void failureOfOne_isNotThatOfTheOther() throws Exception {
        JsonNode product = expiring();
        try (SmtpTestServer server = new SmtpTestServer(null, false)
                .reply("RCPT TO:<anna@example.org>", "451 later")) {
            change(Map.of("notifications.smtpPort", server.port()));
            runAt(SEVEN);
            assertThat(deliveries(server)).isEqualTo(1);
            assertThat(fixture.only(product).getMailedAt()).isEqualTo(SEVEN);
        }
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        runAt(SEVEN.plus(HOUR));

        assertThat(received()).containsExactly("anna@example.org");
    }

    private static long deliveries(SmtpTestServer server) {
        return server.commands().stream().filter("DATA"::equals).count();
    }

    @Test // FM-N-2: what is resolved between two attempts is not mailed any more
    void resolvedBetweenAttempts_isNotSent() throws Exception {
        JsonNode product = expiring();
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply("RCPT", "451 later")) {
            change(Map.of("notifications.smtpPort", server.port()));
            runAt(SEVEN);
        }
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        fixture.consume(product, 1);

        runAt(SEVEN.plus(HOUR));

        assertThat(received()).isEmpty();
    }

    @Test // FM-N-4: without mail server nothing is planned; once there is one, only what is open then is mailed
    void withoutMailServer_nothingIsLostOrRepeated() throws Exception {
        change(Map.of("notifications.smtpHost", ""));
        JsonNode old = expiring();
        JsonNode open = expiring();
        runAt(SEVEN);
        fixture.consume(old, 1);
        assertThat(mailRows.count()).isZero();

        change(mailServer(mailbox.getSmtp().getPort(), false));
        runAt(SEVEN.plus(DAY));

        assertThat(received()).hasSize(2);
        assertThat(textTo("anna")).contains(open.get("name").asString()).doesNotContain(old.get("name").asString());
    }

    // --- deletion and clean-up -------------------------------------------------------------------------------------

    @Test // FM-N, W24.4: a user leaves with what they have read and been mailed; the notification stays
    void deletedUser_leavesTheNotification() throws Exception {
        JsonNode product = expiring();
        runAt(SEVEN);
        long id = fixture.only(product).getId();
        reads.save(new NotificationRead(id, anna, SEVEN));

        administration.delete(anna, users.findById(anna).orElseThrow().getVersion());

        assertThat(notifications.existsById(id)).isTrue();
        assertThat(reads.findReaders(List.of(id))).isEmpty();
        assertThat(mailRows.findAll()).extracting(NotificationMail::getUserId).containsExactly(ben);
    }

    @Test // FM-N: resolved ones go after 30 days with all that belongs to them; an open one stays, and is not mailed again
    void cleanUp_removesWhatWasResolvedLongAgo() throws Exception {
        JsonNode resolved = expiring();
        JsonNode open = stock.product();
        fixture.buyToChill(open);
        runAt(SEVEN);
        reads.save(new NotificationRead(fixture.only(resolved).getId(), anna, SEVEN));
        fixture.consume(resolved, 1);

        fixture.at(SEVEN.plus(NotificationCleanUp.RETENTION));
        cleanUp.run();
        assertThat(fixture.of(resolved)).as("not yet").hasSize(1);

        fixture.at(SEVEN.plus(NotificationCleanUp.RETENTION).plusSeconds(1));
        cleanUp.run();
        assertThat(fixture.of(resolved)).isEmpty();
        assertThat(fixture.reported(open)).containsExactly("TO_CHILL");
        assertThat(mailRows.count()).as("they also tell that the open one was mailed").isEqualTo(2);
        mails.run();
        assertThat(received()).hasSize(2);

        fixture.consume(open, 100);
        fixture.at(SEVEN.plus(NotificationCleanUp.RETENTION.multipliedBy(3)));
        cleanUp.run();
        assertThat(mailRows.count()).isZero();
        assertThat(notifications.count()).isZero();
    }
}
