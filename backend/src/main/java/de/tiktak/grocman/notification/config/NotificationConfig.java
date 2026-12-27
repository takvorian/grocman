package de.tiktak.grocman.notification.config;

import de.tiktak.grocman.notification.domain.NotificationChannel;
import de.tiktak.grocman.notification.domain.NotificationSettings;
import de.tiktak.grocman.notification.domain.NotificationType;
import de.tiktak.grocman.notification.domain.SmtpEnvironment;
import de.tiktak.grocman.notification.domain.SmtpSecurity;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import java.time.LocalTime;
import java.util.Set;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of the notification module: its settings (FM-SET "Benachrichtigungen"). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SmtpEnvironment.class)
public class NotificationConfig {

    @Bean
    SettingDefinition<String> smtpHostSetting(NotificationSettings settings) {
        return settings.smtpHost();
    }

    @Bean
    SettingDefinition<Long> smtpPortSetting(NotificationSettings settings) {
        return settings.smtpPort();
    }

    @Bean
    SettingDefinition<SmtpSecurity> smtpSecuritySetting(NotificationSettings settings) {
        return settings.smtpSecurity();
    }

    @Bean
    SettingDefinition<String> smtpUsernameSetting() {
        return NotificationSettings.SMTP_USERNAME;
    }

    @Bean
    SettingDefinition<String> smtpPasswordSetting(NotificationSettings settings) {
        return settings.smtpPassword();
    }

    @Bean
    SettingDefinition<String> mailSenderAddressSetting() {
        return NotificationSettings.SENDER_ADDRESS;
    }

    @Bean
    SettingDefinition<String> mailSenderNameSetting() {
        return NotificationSettings.SENDER_NAME;
    }

    @Bean
    SettingDefinition<LocalTime> dailyMailTimeSetting() {
        return NotificationSettings.DAILY_MAIL_TIME;
    }

    @Bean
    SettingDefinition<Boolean> toChillAtOnceSetting() {
        return NotificationSettings.TO_CHILL_AT_ONCE;
    }

    @Bean
    SettingDefinition<Set<Long>> mailRecipientsSetting() {
        return NotificationSettings.MAIL_RECIPIENTS;
    }

    @Bean
    SettingDefinition<Set<NotificationType>> unsubscribedNotificationsSetting() {
        return NotificationSettings.UNSUBSCRIBED;
    }

    @Bean
    SettingDefinition<Set<NotificationChannel>> toChillChannelsSetting(NotificationSettings settings) {
        return settings.channels(NotificationType.TO_CHILL);
    }

    @Bean
    SettingDefinition<Set<NotificationChannel>> expiringChannelsSetting(NotificationSettings settings) {
        return settings.channels(NotificationType.EXPIRING);
    }

    @Bean
    SettingDefinition<Set<NotificationChannel>> expiredChannelsSetting(NotificationSettings settings) {
        return settings.channels(NotificationType.EXPIRED);
    }

    @Bean
    SettingDefinition<Set<NotificationChannel>> belowMinChannelsSetting(NotificationSettings settings) {
        return settings.channels(NotificationType.BELOW_MIN);
    }

    @Bean
    SettingDefinition<Set<NotificationChannel>> unmappedIngredientsChannelsSetting(NotificationSettings settings) {
        return settings.channels(NotificationType.UNMAPPED_INGREDIENTS);
    }
}
