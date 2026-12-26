package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.setting.domain.SettingCodec;
import de.tiktak.grocman.setting.domain.SettingCodecs;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * FM-SET "Benachrichtigungen" (W23.2), group {@code notifications}, and what each user sets in the profile (W23.5).
 *
 * <p>Recipients (FM-N-2): an administrator marks the users who receive mails ({@link #MAIL_RECIPIENTS}); every user
 * unsubscribes from single events ({@link #UNSUBSCRIBED}). The opt-out names the events a user does not want, so that
 * an event added later reaches everybody. Who receives what is answered by {@link NotificationRecipients}.
 */
@Component
public class NotificationSettings {

    /** Empty: the mail server needs no sign-in. */
    public static final SettingDefinition<String> SMTP_USERNAME = SettingDefinition.global(
            "notifications.smtpUsername", singleLine(Limits.USERNAME), "");

    /** Empty: no mail is sent. */
    public static final SettingDefinition<String> SENDER_ADDRESS = SettingDefinition.global(
            "notifications.senderAddress",
            SettingCodecs.text(Limits.ADDRESS, orEmpty(MailMessage::isAddress), ErrorCodes.FIELD_EMAIL), "");

    /** The name shown beside the sender address. */
    public static final SettingDefinition<String> SENDER_NAME = SettingDefinition.global(
            "notifications.senderName", singleLine(Limits.SENDER_NAME), Limits.PRODUCT_NAME);

    /** FM-N-2: when the daily mail is sent, in the time zone of the installation. */
    public static final SettingDefinition<LocalTime> DAILY_MAIL_TIME = SettingDefinition.global(
            "notifications.dailyMailTime", SettingCodecs.timeOfDay(), LocalTime.of(7, 0));

    /** FM-N-2: "to chill" is also mailed at once, not only with the daily mail. */
    public static final SettingDefinition<Boolean> TO_CHILL_AT_ONCE = SettingDefinition.global(
            "notifications.toChillAtOnce", SettingCodecs.bool(), true);

    /** FM-N-2: ids of the users marked to receive mails. */
    public static final SettingDefinition<Set<Long>> MAIL_RECIPIENTS = SettingDefinition.global(
            "notifications.mailRecipients", SettingCodecs.ids(), Set.of());

    /** FM-N-2, W23.5: the events the user has unsubscribed from. */
    public static final SettingDefinition<Set<NotificationType>> UNSUBSCRIBED = SettingDefinition.perUser(
            "user.unsubscribedNotifications", SettingCodecs.enumSet(NotificationType.class), Set.of());

    private final SettingDefinition<String> smtpHost;
    private final SettingDefinition<Long> smtpPort;
    private final SettingDefinition<SmtpSecurity> smtpSecurity;
    private final SettingDefinition<String> smtpPassword;
    private final Map<NotificationType, SettingDefinition<Set<NotificationChannel>>> channels =
            new EnumMap<>(NotificationType.class);

    /** @throws IllegalStateException when a variable of the environment is not valid; it stops the start */
    public NotificationSettings(SmtpEnvironment defaults) {
        smtpHost = fromEnvironment("GROCMAN_SMTP_HOST must be the name or the IP address of the mail server, without "
                + "port and protocol; other letters than a to z only in the ASCII form (xn--...)",
                () -> SettingDefinition.global("notifications.smtpHost",
                        SettingCodecs.text(Limits.HOST, orEmpty(MailHosts::isValid),
                                ErrorCodes.FIELD_HOST_NAME_INVALID),
                        defaults.host()));
        smtpPort = fromEnvironment("GROCMAN_SMTP_PORT must be a number from 1 to " + Limits.HIGHEST_PORT,
                () -> SettingDefinition.global("notifications.smtpPort",
                        SettingCodecs.integer(1, Limits.HIGHEST_PORT), defaults.port().longValue()));
        smtpSecurity = SettingDefinition.global("notifications.smtpSecurity",
                SettingCodecs.enumValue(SmtpSecurity.class), defaults.security());
        smtpPassword = SettingDefinition.secret("notifications.smtpPassword", Limits.PASSWORD)
                .sentTo(smtpHost, smtpPort, smtpSecurity);
        for (NotificationType type : NotificationType.values()) {
            channels.put(type, SettingDefinition.global(channelsKey(type),
                    SettingCodecs.enumSet(NotificationChannel.class), defaultChannels(type)));
        }
    }

    /** The value itself is not printed: an address pasted by mistake may hold a password. */
    private static <T> SettingDefinition<T> fromEnvironment(String rule, Supplier<SettingDefinition<T>> definition) {
        try {
            return definition.get();
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException(rule, invalid);
        }
    }

    private static Predicate<String> orEmpty(Predicate<String> rule) {
        return rule.or(String::isEmpty);
    }

    private static String channelsKey(NotificationType type) {
        return switch (type) {
            case TO_CHILL -> "notifications.toChillChannels";
            case EXPIRING -> "notifications.expiringChannels";
            case EXPIRED -> "notifications.expiredChannels";
            case BELOW_MIN -> "notifications.belowMinChannels";
            case UNMAPPED_INGREDIENTS -> "notifications.unmappedIngredientsChannels";
        };
    }

    /**
     * As in the sketch W23, where "expiring" has two rows: the best-before date without the app, the use-by date with
     * it. There is one event for both, so it uses all channels: nobody shall miss a use-by date.
     */
    private static Set<NotificationChannel> defaultChannels(NotificationType type) {
        return switch (type) {
            case TO_CHILL, EXPIRING -> Set.of(NotificationChannel.UI, NotificationChannel.EMAIL,
                    NotificationChannel.APP);
            case EXPIRED -> Set.of(NotificationChannel.UI, NotificationChannel.EMAIL);
            case BELOW_MIN, UNMAPPED_INGREDIENTS -> Set.of(NotificationChannel.UI);
        };
    }

    private static SettingCodec<String> singleLine(int maxLength) {
        return SettingCodecs.text(maxLength, Limits.SINGLE_LINE.asMatchPredicate(),
                ErrorCodes.FIELD_TEXT_INVALID_CHARACTER);
    }

    /** Name or IP address of the mail server; empty: no mail is sent. */
    public SettingDefinition<String> smtpHost() {
        return smtpHost;
    }

    public SettingDefinition<Long> smtpPort() {
        return smtpPort;
    }

    public SettingDefinition<SmtpSecurity> smtpSecurity() {
        return smtpSecurity;
    }

    /** Q-SEC-9: stored encrypted, sent only to the server it was entered for. */
    public SettingDefinition<String> smtpPassword() {
        return smtpPassword;
    }

    /** FM-N-2: the channels switched on for an event. */
    public SettingDefinition<Set<NotificationChannel>> channels(NotificationType type) {
        return channels.get(type);
    }

    /** What the values may be. In a class of its own, because the definitions above are built from it. */
    private static final class Limits {

        static final int HOST = 253;
        static final int HIGHEST_PORT = 65_535;
        static final int USERNAME = 254;
        static final int PASSWORD = 500;
        static final int ADDRESS = 254;
        static final int SENDER_NAME = 100;
        static final String PRODUCT_NAME = "GrocMan";
        static final Pattern SINGLE_LINE = Pattern.compile("[^\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]*");

        private Limits() {
        }
    }
}
