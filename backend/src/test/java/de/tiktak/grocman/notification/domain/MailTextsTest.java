package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.TextPattern;
import de.tiktak.grocman.security.domain.UserContact;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-N-4, Q-I18N-3: mails in the language of the recipient; addresses; the error code of each failure (W23.2). */
class MailTextsTest {

    private static final Map<String, String> TEXTS = Map.of(
            "de:line", "{0}: {1} {2}, MHD {3}", "en:line", "{0}: {1} {2}, due {3}",
            "de:unit", "Stück", "en:unit", "pieces");

    private final MailTexts texts = new MailTexts(new FixedTexts());

    @Test // FM-N-4: numbers, dates and nested texts follow the language
    void arguments_areWrittenInTheLanguage() {
        MailText line = MailText.of("line", "Eier", new BigDecimal("2.5"), MailText.of("unit"),
                LocalDate.of(2026, 12, 19));
        MailContent content = new MailContent(line, List.of(List.of(line, MailText.of("unit")),
                List.of(MailText.of("unit"))));

        assertThat(texts.subject(content, Locale.GERMAN)).isEqualTo("Eier: 2,5 Stück, MHD 19.12.2026");
        assertThat(texts.subject(content, Locale.ENGLISH)).isEqualTo("Eier: 2.5 pieces, due Dec 19, 2026");
        assertThat(texts.body(content, Locale.GERMAN))
                .isEqualTo("Eier: 2,5 Stück, MHD 19.12.2026\r\nStück\r\n\r\nStück\r\n");
    }

    @Test // FM-N-4: an argument cannot add a header
    void subject_isOneLine() {
        MailContent content = new MailContent(
                MailText.of("line", "Eier\r\nBcc: eve@example.org", 1, "x", "y\u2028z\n"), List.of());

        assertThat(texts.subject(content, Locale.ENGLISH)).isEqualTo("Eier Bcc: eve@example.org: 1 x, due y z");
    }

    @Test // FM-N-4: the user's language, else that of the installation
    void language_ofTheRecipient() {
        assertThat(texts.language(user("en"))).isEqualTo(Locale.ENGLISH);
        assertThat(texts.language(user(null))).isEqualTo(Locale.GERMAN);
        assertThat(texts.language(user("fr"))).isEqualTo(Locale.GERMAN); // no texts any more
    }

    @Test // FM-N-4: a name beside the address, a domain with an umlaut
    void address_withNameAndInternationalDomain() throws Exception {
        InternetAddress address = MailMessage.address("jörg@example.org".replace('ö', 'o'), "Müller, Jörg");
        assertThat(address.getPersonal()).isEqualTo("Müller, Jörg");
        assertThat(address.toString()).matches("\\p{ASCII}*<jorg@example\\.org>");

        assertThat(MailMessage.address("a@müller.example.org", "A").getAddress())
                .isEqualTo("a@xn--mller-kva.example.org");
    }

    @Test // FM-N-4: the time of the application's clock, an id that names nothing of this machine
    void message_hasDateAndIdOfItsOwn() throws Exception {
        MailMessage message = MailMessage.of(MailMessage.address("grocman@example.org", "GrocMan"),
                MailMessage.address("anna@example.org", "Anna"), "Hello", "Text",
                Instant.parse("2026-12-24T17:30:00Z"));

        assertThat(message.getSentDate()).isEqualTo(Instant.parse("2026-12-24T17:30:00Z"));
        assertThat(message.getHeader("Date")).containsExactly("Thu, 24 Dec 2026 18:30:00 +0100 (CET)");
        assertThat(message.getMessageID()).matches("<[0-9a-f-]{36}@example\\.org>");
    }

    @Test // FM-N-4, Q-NF-5: which day it is depends on a time zone only the caller knows
    void pointInTime_isNoArgument() {
        ZonedDateTime time = Instant.EPOCH.atZone(ZoneOffset.UTC);
        for (Object argument : List.of(time.toInstant(), time, time.toOffsetDateTime(), time.toLocalDateTime(),
                time.toLocalTime(), Date.from(time.toInstant()))) {
            assertThatThrownBy(() -> MailText.of("line", 1, argument)).as(argument.getClass().getName())
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("line");
        }
        assertThat(MailText.of("line", time.toLocalDate()).args()).containsExactly(time.toLocalDate());
    }

    @Test // FM-N-4: what the later package decides on
    void temporaryFailures() {
        assertThat(MailStatus.values()).filteredOn(status -> new MailResult(status, null, false).isTemporary())
                .containsExactly(MailStatus.SERVER_UNREACHABLE, MailStatus.TEMPORARILY_REFUSED, MailStatus.TIMEOUT);
    }

    @ParameterizedTest // FM-N-4: refused here, before anything else could come of it
    @ValueSource(strings = {"nobody", "@example.org", "jörg@example.org", "a b@example.org", "a@", "a@exa mple.org",
        "a@example.org\r\nRCPT TO:<eve@example.org>", "a,b@example.org", "a..b@example.org", "a@b..example.org",
        "<a@example.org>", "a@-.example.org"})
    void address_nothingCanBeSentTo(String email) {
        assertThatThrownBy(() -> MailMessage.address(email, "A")).isInstanceOf(AddressException.class);
    }

    @ParameterizedTest // W23.2: every failure has a code
    @EnumSource(value = MailStatus.class, names = "SENT", mode = EnumSource.Mode.EXCLUDE)
    void everyFailure_hasAnErrorCode(MailStatus failure) {
        assertThat(TestMailService.errorCode(failure)).startsWith("MAIL_");
    }

    @Test // W23.2
    void errorCodes_sayWhatHappened() {
        Map<MailStatus, String> codes = new EnumMap<>(MailStatus.class);
        Set.of(MailStatus.USER_INACTIVE, MailStatus.TIMEOUT, MailStatus.ENCRYPTION_FAILED)
                .forEach(status -> codes.put(status, TestMailService.errorCode(status)));
        assertThat(codes).containsOnly(Map.entry(MailStatus.USER_INACTIVE, ErrorCodes.MAIL_ADDRESS_MISSING),
                Map.entry(MailStatus.TIMEOUT, ErrorCodes.MAIL_TIMEOUT),
                Map.entry(MailStatus.ENCRYPTION_FAILED, ErrorCodes.MAIL_ENCRYPTION_FAILED));
        assertThatThrownBy(() -> TestMailService.errorCode(MailStatus.SENT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static UserContact user(String language) {
        return new UserContact(1, "Anna", "anna@example.org", language, true);
    }

    private static final class FixedTexts implements MessageResolver {

        @Override
        public String resolve(String key, Locale locale, Object... args) {
            return TextPattern.fill(TEXTS.get(locale.toLanguageTag() + ":" + key), args);
        }

        @Override
        public Set<Locale> supportedLocales() {
            return Set.of(Locale.ENGLISH, Locale.GERMAN);
        }

        @Override
        public Locale defaultLocale() {
            return Locale.GERMAN;
        }
    }
}
