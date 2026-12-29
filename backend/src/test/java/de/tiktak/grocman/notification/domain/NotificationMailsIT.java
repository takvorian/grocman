package de.tiktak.grocman.notification.domain;

import static de.tiktak.grocman.notification.domain.NotificationFixture.TODAY;
import static de.tiktak.grocman.notification.domain.NotificationTestData.mailServer;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.notification.persistence.NotificationGuardRepository;
import de.tiktak.grocman.notification.persistence.NotificationMailRepository;
import de.tiktak.grocman.notification.persistence.NotificationReadRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.UserAdministrationService;
import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.stock.api.DivisionClient;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.domain.StockStatusService;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import de.tiktak.grocman.testsupport.MutableClockConfiguration;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.mail.Message;
import jakarta.mail.internet.MimeMessage;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;

/**
 * The mails about notifications (FM-N-2, FM-N-4, D56 h), sent to mail servers inside this JVM. Before the daily mail
 * all stock of the house is looked at, so these tests have a database of their own, emptied before each of them.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ContextConfiguration(initializers = NotificationMailsIT.MailsDatabase.class)
@Import({TestUsers.class, MutableClockConfiguration.class, NotificationTestData.class, NotificationFixture.class})
@ExtendWith(OutputCaptureExtension.class)
class NotificationMailsIT {

    /** The database of this test only. */
    public static class MailsDatabase extends TestDatabaseInitializer {

        public MailsDatabase() {
            super("grocman_notification_mails");
        }
    }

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
    private NotificationRun run;
    @Autowired
    private NotificationMailQueue queue;
    @Autowired
    private NotificationMailTexts texts;
    @Autowired
    private MailService service;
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
    @Autowired
    private StockBookingRepository bookings;
    @Autowired
    private StockEntryRepository entries;
    @Autowired
    private ProductRepository products;
    @Autowired
    private CurrentUser currentUser;
    @Autowired
    private NotificationRecipients recipients;
    @Autowired
    private NotificationGuardRepository guard;
    @Autowired
    private StockStatusService statuses;
    @Autowired
    private Clock clock;
    @Autowired
    private MailTexts mailTexts;
    @Autowired
    private UserDirectory directory;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private GreenMail mailbox;
    private long anna;
    private long ben;

    @BeforeEach
    void setUp() throws Exception {
        data.resetSettings();
        stock = fixture.stock();
        emptyTheHouse();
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

    /**
     * No stock, and no product that could lack some. The transactions stay, without rows: one that was reversed and its
     * reversal refer to each other, so MariaDB deletes neither.
     */
    private void emptyTheHouse() {
        bookings.deleteAllInBatch();
        entries.deleteAllInBatch();
        List<Product> all = products.findAll();
        all.forEach(product -> product.setActive(false));
        products.saveAll(all);
    }

    private void change(Map<String, Object> settings) throws Exception {
        assertThat(data.change(settings).andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    private void runAt(Instant time) {
        fixture.at(time);
        mails.sendDue();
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
                %1$s: 1 g, %2$s, best before Mar 10, 2026

                Below minimum stock:
                %1$s: 1 g in stock, minimum stock 2.5 g, missing 1.5 g

                You receive this mail because your user is marked as a recipient of notifications. You can \
                unsubscribe from single events in your profile.""".formatted(name, place));
        assertThat(mailTo("ben").getSubject()).isEqualTo("GrocMan: Neues zu Ihrem Bestand");
        assertThat(textTo("ben")).startsWith("""
                Zu kühlen:
                %1$s: 1 g, %2$s, zu kühlen ab 09.03.2026

                Abgelaufen:
                %1$s: 1 g, %2$s, mindestens haltbar bis 10.03.2026

                Mindestbestand unterschritten:
                %1$s: 1 g vorhanden, Mindestbestand 2,5 g, es fehlen 1,5 g
                """.formatted(name, place));
        assertThat(fixture.of(milk)).allMatch(one -> SEVEN.equals(one.getMailedAt()));
    }

    @Test // FM-N-2, FM-ST-2, FM-CH-4: state, opened, where to chill it, and "use by" where the date means that
    void lines_describeTheEntry() throws Exception {
        JsonNode fridge = fixture.location("COOLING");
        JsonNode meat = stock.product("dueType", "USE_BY", "consumeLocationId", id(fridge));
        JsonNode cooked = fixture.changeState(fixture.buy(meat, 1, "dueDate", "2026-03-12", "chillFrom",
                "2026-03-10"), Map.of());
        fixture.book(DivisionClient.OPENINGS, body("stockEntryId", id(cooked)));
        JsonNode opened = fixture.buy(stock.product(), 2, "dueDate", "2026-03-12", "opened", true);
        JsonNode peeled = fixture.changeState(fixture.buy(stock.product(), 3, "dueDate", "2026-03-12"), Map.of());

        runAt(SEVEN);

        String place = cooked.at("/location/name").asString();
        String name = cooked.at("/product/name").asString() + " (" + cooked.at("/state/name").asString();
        assertThat(textTo("anna").lines()).contains(
                "%s, opened): 1 g, %s, to chill from Mar 10, 2026, move to %s".formatted(name, place,
                        fridge.get("name").asString()),
                "%s, opened): 1 g, %s, use by Mar 12, 2026".formatted(name, place),
                "%s (opened): 2 g, %s, best before Mar 12, 2026".formatted(opened.at("/product/name").asString(),
                        opened.at("/location/name").asString()),
                "%s (%s): 3 g, %s, best before Mar 12, 2026".formatted(peeled.at("/product/name").asString(),
                        peeled.at("/state/name").asString(), peeled.at("/location/name").asString()));
        assertThat(textTo("ben").lines()).contains(
                "%s, geöffnet): 1 g, %s, zu kühlen ab 10.03.2026, umlagern nach %s".formatted(name, place,
                        fridge.get("name").asString()),
                "%s, geöffnet): 1 g, %s, zu verbrauchen bis 12.03.2026".formatted(name, place));
    }

    @Test // FM-N-2, FM-U-4: stock of a child product that does not convert is not counted, and the mail says so
    void incompleteMinimum_isSaid() throws Exception {
        change(Map.of("notifications.belowMinChannels", List.of("EMAIL")));
        JsonNode parent = stock.product("minStockAmount", 10);
        JsonNode packs = stock.packageUnit();
        JsonNode child = stock.product("parentProductId", id(parent), "stockUnitId", id(packs));
        stock.purchase("productId", id(child), "amount", 1, "unit", packs.get("abbreviation").asString());

        runAt(SEVEN);

        assertThat(textTo("anna")).contains(parent.get("name").asString() + ": 0 g in stock, minimum stock 10 g, "
                + "missing 10 g. Stock of other products that counts here could not be converted");
    }

    @ParameterizedTest // FM-N-2, Q-NF-5: time and day are those of the installation, not of the JVM (Europe/Berlin)
    @CsvSource({"07:00, 2026-03-11T10:59:59Z, 2026-03-11T11:00:00Z",
        "20:30, 2026-03-12T00:29:59Z, 2026-03-12T00:30:00Z"})
    void dailyTime_isThatOfTheInstallation(String time, Instant before, Instant due) throws Exception {
        change(Map.of(TIME_ZONE, "America/New_York", DAILY_TIME, time));
        expiring();

        runAt(before);
        assertThat(received()).isEmpty();
        runAt(due);
        assertThat(received()).hasSize(2);
    }

    @Test // FM-N-1, FM-N-2: shortly after midnight, before any hourly run, the mail knows that the day has changed
    void dailyMail_saysWhatIsSoToday() throws Exception {
        change(Map.of(DAILY_TIME, "00:01"));
        fixture.at(SEVEN);
        fixture.buy(stock.product(), 1, "dueDate", TODAY.toString());

        runAt(Instant.parse("2026-03-11T23:01:00Z"));

        assertThat(textTo("anna")).startsWith("Expired:").doesNotContain("Expiring soon");
    }

    @Test // FM-N-2: at the set time, once a day, and the next day only what is new
    void collectedMail_isSentOnceADay() throws Exception {
        JsonNode first = expiring();
        mails.sendDue();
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
        mails.sendDue();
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
        mails.sendDue();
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

    // --- the preview (W23.2) -----------------------------------------------------------------------------------------

    private JsonNode preview(long userId) throws Exception {
        return stock.expect(stock.getAs("/api/v1/notifications/daily-mail-preview",
                NotificationTestData.as(userId, Permission.SETTINGS_ADMIN)), 200);
    }

    /** The body as the mail has it. */
    private static String text(JsonNode preview) {
        return preview.at("/mail/paragraphs").valueStream().map(paragraph -> paragraph.valueStream()
                .map(JsonNode::asString).collect(Collectors.joining("\n"))).collect(Collectors.joining("\n\n"));
    }

    private void assertObstacle(JsonNode preview, String obstacle, boolean withMail) {
        assertThat(preview.get("wouldBeSent").asBoolean()).isFalse();
        assertThat(preview.get("obstacle").asString()).isEqualTo(obstacle);
        assertThat(preview.has("mail")).isEqualTo(withMail);
    }

    @Test // W23.2, FM-N-2, FM-N-4: word for word what is sent a moment later, to each recipient in their language
    void preview_isTheMail() throws Exception {
        change(Map.of("notifications.belowMinChannels", List.of("EMAIL")));
        fixture.buy(stock.product("minStockAmount", 2.5), 1, "dueDate", "2026-03-10", "chillFrom", "2026-03-09");
        fixture.buy(stock.product(), 2, "dueDate", "2026-03-12", "opened", true);
        data.changeOwn(ben, Map.of("user.unsubscribedNotifications", List.of("BELOW_MIN")));
        JsonNode forAnna = preview(anna);
        JsonNode forBen = preview(ben);

        runAt(SEVEN);

        assertThat(forAnna.get("wouldBeSent").asBoolean()).isTrue();
        assertThat(forAnna.has("obstacle")).isFalse();
        assertThat(forAnna.at("/mail/language").asString()).isEqualTo("en");
        assertThat(forAnna.at("/mail/subject").asString()).isEqualTo(mailTo("anna").getSubject());
        assertThat(text(forAnna)).isEqualTo(textTo("anna")).contains("Below minimum stock:");
        assertThat(forBen.at("/mail/language").asString()).isEqualTo("de");
        assertThat(forBen.at("/mail/subject").asString()).isEqualTo(mailTo("ben").getSubject());
        assertThat(text(forBen)).isEqualTo(textTo("ben")).doesNotContain("Mindestbestand unterschritten");
    }

    @Test // W23.2, FM-N-1: the day has changed since the last run: the preview knows it as the mail does
    void preview_saysWhatIsSoNow() throws Exception {
        change(Map.of(DAILY_TIME, "00:01"));
        fixture.at(SEVEN);
        JsonNode expired = stock.product();
        fixture.buy(expired, 1, "dueDate", TODAY.toString());
        fixture.at(Instant.parse("2026-03-11T23:01:00Z"));

        JsonNode preview = preview(anna);

        assertThat(fixture.reported(expired)).as("no run").containsExactly("EXPIRING");
        assertThat(text(preview)).startsWith("Expired:").doesNotContain("Expiring soon");
        mails.sendDue();
        assertThat(text(preview)).isEqualTo(textTo("anna"));
    }

    @Test // FM-N-2, W23.2: same product, same date: by stock entry, whichever was reported first, in mail and preview
    void linesOfTheSameProductAndDate_areInTheOrderOfTheEntries() throws Exception {
        JsonNode product = stock.product();
        String date = TODAY.plusDays(3).toString();
        JsonNode first = fixture.buy(product, 1, "dueDate", TODAY.plusYears(1).toString());
        fixture.buy(product, 2, "dueDate", date);
        assertThat(fixture.reported(product)).containsExactly("EXPIRING");
        fixture.correct(first, "dueDate", date);
        assertThat(fixture.of(product)).extracting(Notification::getStockEntryId).last().isEqualTo(id(first));

        JsonNode preview = preview(anna);
        runAt(SEVEN);

        assertThat(textTo("anna")).isEqualTo(text(preview)).containsSubsequence(": 1 g,", ": 2 g,");
    }

    @Test // W23.2, D64: a booking committed while the preview reads does not mix what was so with what is so
    void preview_isOfOneMoment() throws Exception {
        JsonNode product = stock.product();
        JsonNode entry = fixture.buy(product, 1, "dueDate", TODAY.plusDays(3).toString());
        NotificationRepository between = mock(NotificationRepository.class, delegatesTo(notifications));
        doAnswer(_ -> {
            inAnotherThread(() -> {
                fixture.correct(entry, "dueDate", TODAY.minusDays(1).toString());
                return null;
            });
            return notifications.findOpen();
        }).when(between).findOpen();
        DailyMailPreviewService service = new DailyMailPreviewService(currentUser, recipients,
                new NotificationRun(between, guard, statuses, clock, transactionManager), queue, texts, mailTexts,
                directory, transactionManager);

        DailyMailPreview preview = as(anna, service::forCurrentUser);

        assertThat(fixture.reported(product)).as("booked meanwhile").containsExactly("-EXPIRING", "EXPIRED");
        assertThat(preview.mail().paragraphs().getFirst()).satisfiesExactly(
                heading -> assertThat(heading).isEqualTo("Expiring soon:"),
                line -> assertThat(line).endsWith("best before Mar 14, 2026"));
    }

    private static void inAnotherThread(Callable<?> action) throws Exception {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            executor.submit(action).get();
        }
    }

    private static <T> T as(long user, Callable<T> action) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(new AuthenticatedUser(user,
                "reader", Set.of(Permission.SETTINGS_ADMIN), false), null));
        try {
            return action.call();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test // W23.2: nothing is sent, stored or noted, and the mail of the day comes as if nobody had looked
    void preview_changesNothing() throws Exception {
        JsonNode product = stock.product();
        stock.purchase("productId", id(product), "amount", 1, "unit", "g", "dueDate", TODAY.toString());

        assertThat(preview(anna).get("wouldBeSent").asBoolean()).isTrue();

        assertThat(fixture.of(product)).isEmpty();
        assertThat(mailRows.count()).isZero();
        assertThat(received()).isEmpty();
        runAt(SEVEN);
        assertThat(received()).hasSize(2);
    }

    @Test // W23.2, FM-N-2: nothing to say, also once everything has been mailed; then only what is new
    void preview_namesOnlyNews() throws Exception {
        assertNothingToSay(preview(anna));
        JsonNode first = expiring();
        runAt(SEVEN);
        assertNothingToSay(preview(anna));

        JsonNode second = expiring();

        assertThat(text(preview(anna))).contains(second.get("name").asString())
                .doesNotContain(first.get("name").asString());
    }

    private void assertNothingToSay(JsonNode preview) {
        assertThat(preview.propertyNames()).containsExactly("wouldBeSent");
        assertThat(preview.get("wouldBeSent").asBoolean()).isFalse();
    }

    @Test // W23.2, D56 h: a mail tried again today says it itself; the next day the daily mail takes its place
    void preview_besideAMailThatWaits() throws Exception {
        String name = expiring().get("name").asString();
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply("RCPT", "451 come back")) {
            change(body(RECIPIENTS, Long.toString(anna), "notifications.smtpPort", server.port()));
            runAt(SEVEN);
            assertNothingToSay(preview(anna));

            fixture.at(SEVEN.plus(DAY));
            assertThat(text(preview(anna))).contains(name);
        }
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        JsonNode preview = preview(anna);
        mails.sendDue();
        assertThat(text(preview)).isEqualTo(textTo("anna"));
    }

    @Test // W23.2, D56 h: what was in a mail that was given up is news again
    void preview_afterAMailThatWasGivenUp() throws Exception {
        String name = expiring().get("name").asString();
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply("MAIL", "530 sign in, secret-reply")) {
            change(Map.of("notifications.smtpPort", server.port()));
            runAt(SEVEN);
            JsonNode preview = preview(anna);
            assertThat(text(preview)).contains(name);
            assertThat(preview.toString()).as("Q-SEC-9").doesNotContain("secret-reply");
        }
    }

    @Test // W23.2, FM-N-2: why nothing would come; what only the sending lacks does not hide the mail
    void preview_namesTheObstacle() throws Exception {
        String name = expiring().get("name").asString();
        long carl = data.createUser("Carl", "carl@example.org", "en");
        long without = data.createUser("Cleo", null, "en");
        long invalid = data.createUser("Jörg", "jörg@example.org", "en");
        change(body(RECIPIENTS, anna + "," + without + "," + invalid));

        assertObstacle(preview(carl), "NOT_A_RECIPIENT", false);
        assertObstacle(preview(without), "ADDRESS_MISSING", false);
        assertObstacle(preview(invalid), "ADDRESS_INVALID", true);
        assertObstacle(preview(999_999_999), "USER_INACTIVE", false);

        data.changeOwn(anna, Map.of("user.unsubscribedNotifications", List.of("EXPIRING")));
        assertNothingToSay(preview(anna));
        data.changeOwn(anna, Map.of("user.unsubscribedNotifications", List.of("EXPIRING", "EXPIRED", "TO_CHILL")));
        assertObstacle(preview(anna), "UNSUBSCRIBED", false);

        data.changeOwn(anna, Map.of("user.unsubscribedNotifications", List.of()));
        change(body("notifications.smtpHost", null));
        JsonNode withoutServer = preview(anna);
        assertObstacle(withoutServer, "NO_MAIL_SERVER", true);
        assertThat(text(withoutServer)).contains(name);
        for (String event : List.of("toChill", "expiring", "expired")) {
            change(Map.of("notifications." + event + "Channels", List.of("UI")));
        }
        assertObstacle(preview(anna), "EVENT_NOT_MAILED", false);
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

        mails.sendDue();
        mails.sendDue();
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
        mails.sendDue();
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

    @Test // D56 h: a wrong password is nobody's fault but the installation's: once right, what is open is mailed
    void failureOfTheInstallation_isMadeUpForByTheNextDailyMail() throws Exception {
        JsonNode product = expiring();
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply("MAIL", "530 sign in first")) {
            change(Map.of("notifications.smtpPort", server.port()));
            runAt(SEVEN);
            runAt(SEVEN.plus(HOUR));
            assertThat(server.commands()).filteredOn(line -> line.startsWith("MAIL")).as("once each").hasSize(2);
        }
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        mails.sendDue();
        assertThat(received()).as("not before the next daily mail").isEmpty();

        runAt(SEVEN.plus(DAY));

        assertThat(received()).hasSize(2);
        assertThat(textTo("anna")).contains(product.get("name").asString());
    }

    @Test // FM-N-2: a mail of yesterday that still waits is dropped for the one of today, which says all that is open
    void waitingMailOfYesterday_givesWayToThatOfToday() throws Exception {
        JsonNode old = expiring();
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply("RCPT", "451 later")) {
            change(Map.of("notifications.smtpPort", server.port()));
            runAt(SEVEN);
        }
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        JsonNode recent = expiring();

        runAt(SEVEN.plus(DAY));
        runAt(SEVEN.plus(DAY).plus(HOUR));

        assertThat(received()).containsExactlyInAnyOrder("anna@example.org", "ben@example.org");
        assertThat(textTo("anna")).contains(old.get("name").asString(), recent.get("name").asString());
    }

    @ParameterizedTest // FM-N-2, D56 h: the application ends during the first mail; after the start nothing is missing
    @CsvSource({"RCPT, 2", "., 1"})
    void applicationEndingWhileSending_losesNoMail(String silentAt, int sentLater) throws Exception {
        expiring();
        fixture.at(SEVEN);
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply(silentAt, SmtpTestServer.SILENCE)) {
            change(Map.of("notifications.smtpPort", server.port()));
            try (NotificationMails ending = new NotificationMails(run, queue, texts, service)) {
                ending.run();
                server.awaitCommand(silentAt);
            }
            assertThat(attempts(server)).as("the second mail is not begun").isEqualTo(1);
        }
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));

        mails.sendDue();
        runAt(SEVEN.plus(DAY));

        assertThat(received()).as("without the one that may have arrived").hasSize(sentLater);
        assertThat(mailRows.findAll()).extracting(NotificationMail::getAttempts).containsOnly(1);
    }

    @Test // FM-N-2: a server that is down is asked once in a round; the other mail counts no attempt and goes out next
    void serverDown_costsTheOthersNoAttempt() throws Exception {
        expiring();
        change(Map.of("notifications.smtpPort", closedPort()));
        runAt(SEVEN);
        assertThat(mailRows.findAll()).extracting(NotificationMail::getAttempts).containsExactlyInAnyOrder(0, 1);

        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        mails.sendDue();
        assertThat(received()).hasSize(1);
        runAt(SEVEN.plus(HOUR));
        assertThat(received()).containsExactlyInAnyOrder("anna@example.org", "ben@example.org");
    }

    private static int closedPort() throws Exception {
        try (ServerSocket free = new ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"))) {
            return free.getLocalPort();
        }
    }

    private static long attempts(SmtpTestServer server) {
        return server.commands().stream().filter(command -> command.startsWith("RCPT")).count();
    }

    @Test // D56 h: "to chill" at once that was given up is not tried every minute, only once more with the daily mail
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

    @Test // D56 h: a server that wants a sign-in may refuse every address instead: one attempt each a day, nothing lost
    void refusedRecipients_getTheNextDailyMailOnceTheSettingsAreRight() throws Exception {
        JsonNode product = expiring();
        try (SmtpTestServer server = new SmtpTestServer(null, false)
                .reply("RCPT", "554 5.7.1 Relay access denied")) {
            change(Map.of("notifications.smtpPort", server.port()));
            runAt(SEVEN);
            runAt(SEVEN.plus(HOUR));
            assertThat(attempts(server)).as("one for each of the two").isEqualTo(2);
            runAt(SEVEN.plus(DAY));
            runAt(SEVEN.plus(DAY).plus(HOUR));
            assertThat(attempts(server)).as("and one more the next day").isEqualTo(4);
        }
        assertThat(fixture.only(product).getMailedAt()).isNull();
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));

        runAt(SEVEN.plus(DAY.multipliedBy(2)));
        runAt(SEVEN.plus(DAY.multipliedBy(3)));

        assertThat(received()).containsExactlyInAnyOrder("anna@example.org", "ben@example.org");
        assertThat(textTo("anna")).contains(product.get("name").asString());
    }

    @Test // D56 h: the content refused at the very end: made up for, and the log does not blame the settings alone
    void refusedContent_isLoggedWithoutMisleading(CapturedOutput output) throws Exception {
        expiring();
        change(body(RECIPIENTS, Long.toString(anna)));
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply(".", "554 secret-reply")) {
            change(Map.of("notifications.smtpPort", server.port()));
            runAt(SEVEN);
        }
        assertThat(output.getAll()).contains("to user " + anna + " failed: NOT_SENT. What is still open goes into the "
                + "next daily mail", "a setting of the mail server, the address of the user or a rule of the mail server")
                .doesNotContain("secret-reply", "anna@example.org");

        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        runAt(SEVEN.plus(DAY));

        assertThat(received()).containsExactly("anna@example.org");
    }

    @Test // D56 h: perhaps arrived: never sent again, not even with a daily mail
    void unclearFailure_isNeverRepeated() throws Exception {
        JsonNode product = expiring();
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply(".", SmtpTestServer.HANG_UP)) {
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
        assertThat(fixture.only(product).getMailedAt()).as("of the first mail").isEqualTo(SEVEN);
    }

    private static long deliveries(SmtpTestServer server) {
        return server.commands().stream().filter("DATA"::equals).count();
    }

    @ParameterizedTest // FM-N-2: what is resolved between two attempts is not mailed any more
    @EnumSource(BetweenAttempts.class)
    void changedBetweenAttempts_isNotSent(BetweenAttempts change) throws Exception {
        JsonNode product = stock.product();
        JsonNode entry = fixture.buy(product, 1, "dueDate", TODAY.plusDays(3).toString());
        change(body(RECIPIENTS, Long.toString(anna)));
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply("RCPT", "451 later")) {
            change(Map.of("notifications.smtpPort", server.port()));
            runAt(SEVEN);
        }
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        switch (change) {
            case RESOLVED_BUT_IN_STOCK -> fixture.correct(entry, "dueDate", TODAY.plusDays(300).toString());
            case USED_UP_AHEAD_OF_ITS_RUN -> stock.expect(stock.post("/api/v1/stock/consumptions", body("lines",
                    List.of(body("productId", id(product), "amount", 1, "unit", "g"))), StockClient.newKey(),
                    stock.user()), 200);
            case UNSUBSCRIBED -> data.changeOwn(anna, Map.of("user.unsubscribedNotifications", List.of("EXPIRING")));
        }
        assertThat(fixture.only(product).isOpen()).isEqualTo(change != BetweenAttempts.RESOLVED_BUT_IN_STOCK);

        runAt(SEVEN.plus(HOUR));

        assertThat(received()).isEmpty();
        assertThat(mailRows.findAll()).extracting(NotificationMail::getAttempts).as("begun").containsExactly(2);
    }

    @ParameterizedTest // FM-N-2: an attempt that had nothing to say has mailed nothing: once it is so again, it is news
    @EnumSource(NotForNow.class)
    void leftOutForNow_isInTheNextDailyMail(NotForNow reason) throws Exception {
        JsonNode product = expiring();
        change(body(RECIPIENTS, Long.toString(anna)));
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply("RCPT", "451 later")) {
            change(Map.of("notifications.smtpPort", server.port()));
            runAt(SEVEN);
        }
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        JsonNode booking = null;
        switch (reason) {
            case NO_RECIPIENT -> change(body(RECIPIENTS, Long.toString(ben)));
            case UNSUBSCRIBED -> data.changeOwn(anna, Map.of("user.unsubscribedNotifications", List.of("EXPIRING")));
            case USED_UP_BY_MISTAKE -> booking = stock.expect(stock.post("/api/v1/stock/consumptions", body("lines",
                    List.of(body("productId", id(product), "amount", 1, "unit", "g"))), StockClient.newKey(),
                    stock.user()), 200);
        }
        runAt(SEVEN.plus(HOUR));
        assertThat(received()).isEmpty();

        switch (reason) {
            case NO_RECIPIENT -> change(body(RECIPIENTS, Long.toString(anna)));
            case UNSUBSCRIBED -> data.changeOwn(anna, Map.of("user.unsubscribedNotifications", List.of()));
            case USED_UP_BY_MISTAKE -> fixture.reverse(booking);
        }
        assertThat(fixture.reported(product)).as("open all the time").containsExactly("EXPIRING");
        runAt(SEVEN.plus(DAY));

        assertThat(received()).containsExactly("anna@example.org");
        assertThat(textTo("anna")).contains(product.get("name").asString());
    }

    private enum NotForNow {
        NO_RECIPIENT, UNSUBSCRIBED, USED_UP_BY_MISTAKE
    }

    @Test // FM-N-2: the same for a part of a mail: what the user did not want when it was sent has not been mailed
    void unsubscribedPartOfAMail_isStillNews() throws Exception {
        JsonNode expiring = expiring();
        JsonNode chill = stock.product();
        fixture.buyToChill(chill);
        change(body(RECIPIENTS, Long.toString(anna)));
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply("RCPT", "451 later")) {
            change(Map.of("notifications.smtpPort", server.port()));
            runAt(SEVEN);
        }
        change(Map.of("notifications.smtpPort", mailbox.getSmtp().getPort()));
        data.changeOwn(anna, Map.of("user.unsubscribedNotifications", List.of("EXPIRING")));
        runAt(SEVEN.plus(HOUR));
        assertThat(textTo("anna")).contains(chill.get("name").asString())
                .doesNotContain(expiring.get("name").asString());
        data.changeOwn(anna, Map.of("user.unsubscribedNotifications", List.of()));

        runAt(SEVEN.plus(DAY));

        assertThat(received()).hasSize(2);
        assertThat(textTo("anna")).contains(expiring.get("name").asString())
                .doesNotContain(chill.get("name").asString());
    }

    private enum BetweenAttempts {
        RESOLVED_BUT_IN_STOCK, USED_UP_AHEAD_OF_ITS_RUN, UNSUBSCRIBED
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

    @Test // FM-N: resolved ones go after 30 days with all that belongs to them; an open one stays, not mailed again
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
        mails.sendDue();
        assertThat(received()).hasSize(2);

        fixture.consume(open, 100);
        fixture.at(SEVEN.plus(NotificationCleanUp.RETENTION.multipliedBy(3)));
        cleanUp.run();
        assertThat(mailRows.count()).isZero();
        assertThat(notifications.count()).isZero();
    }
}
