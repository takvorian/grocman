import { textKey } from '@/shared/i18n';
import type { SettingTexts } from '@/shared/settings';

/**
 * FM-SET "Benachrichtigungen" (W23.2): the texts of the notification settings (rule in
 * `@/shared/settings/settingTexts.ts`), in page order.
 */
export const SETTING_TEXTS: SettingTexts = {
  'notifications.smtpHost': {
    label: textKey('web.settings.notifications.smtpHost.label'),
    help: textKey('web.settings.notifications.smtpHost.help'),
  },
  'notifications.smtpPort': {
    label: textKey('web.settings.notifications.smtpPort.label'),
    help: textKey('web.settings.notifications.smtpPort.help'),
  },
  'notifications.smtpSecurity': {
    label: textKey('web.settings.notifications.smtpSecurity.label'),
    help: textKey('web.settings.notifications.smtpSecurity.help'),
  },
  'notifications.smtpUsername': {
    label: textKey('web.settings.notifications.smtpUsername.label'),
    help: textKey('web.settings.notifications.smtpUsername.help'),
  },
  'notifications.smtpPassword': {
    label: textKey('web.settings.notifications.smtpPassword.label'),
    help: textKey('web.settings.notifications.smtpPassword.help'),
  },
  'notifications.senderAddress': {
    label: textKey('web.settings.notifications.senderAddress.label'),
    help: textKey('web.settings.notifications.senderAddress.help'),
  },
  'notifications.senderName': {
    label: textKey('web.settings.notifications.senderName.label'),
    help: textKey('web.settings.notifications.senderName.help'),
  },
  'notifications.toChillChannels': {
    label: textKey('web.settings.notifications.toChillChannels.label'),
    help: textKey('web.settings.notifications.toChillChannels.help'),
  },
  'notifications.expiringChannels': {
    label: textKey('web.settings.notifications.expiringChannels.label'),
    help: textKey('web.settings.notifications.expiringChannels.help'),
  },
  'notifications.expiredChannels': {
    label: textKey('web.settings.notifications.expiredChannels.label'),
    help: textKey('web.settings.notifications.expiredChannels.help'),
  },
  'notifications.belowMinChannels': {
    label: textKey('web.settings.notifications.belowMinChannels.label'),
    help: textKey('web.settings.notifications.belowMinChannels.help'),
  },
  'notifications.unmappedIngredientsChannels': {
    label: textKey('web.settings.notifications.unmappedIngredientsChannels.label'),
    help: textKey('web.settings.notifications.unmappedIngredientsChannels.help'),
  },
  'notifications.dailyMailTime': {
    label: textKey('web.settings.notifications.dailyMailTime.label'),
    help: textKey('web.settings.notifications.dailyMailTime.help'),
  },
  'notifications.toChillAtOnce': {
    label: textKey('web.settings.notifications.toChillAtOnce.label'),
    help: textKey('web.settings.notifications.toChillAtOnce.help'),
  },
  'notifications.mailRecipients': {
    label: textKey('web.settings.notifications.mailRecipients.label'),
    help: textKey('web.settings.notifications.mailRecipients.help'),
  },
};
