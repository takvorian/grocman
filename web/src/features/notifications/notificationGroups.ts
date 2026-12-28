/**
 * W23.2: which settings stand together on the page, by the ids of their groups in page order. `notificationGroups.spec`
 * checks that every notification setting is in exactly one of them.
 */
export const NOTIFICATION_GROUPS = {
  server: ['notifications.smtpHost', 'notifications.smtpPort', 'notifications.smtpSecurity',
    'notifications.smtpUsername', 'notifications.smtpPassword'],
  sender: ['notifications.senderAddress', 'notifications.senderName'],
  events: ['notifications.toChillChannels', 'notifications.expiringChannels', 'notifications.expiredChannels',
    'notifications.belowMinChannels', 'notifications.unmappedIngredientsChannels'],
  delivery: ['notifications.dailyMailTime', 'notifications.toChillAtOnce'],
  recipients: ['notifications.mailRecipients'],
} as const satisfies Record<string, readonly string[]>;

/** What a test mail depends on. */
export const MAIL_SETTINGS: readonly string[] = [...NOTIFICATION_GROUPS.server, ...NOTIFICATION_GROUPS.sender];

export const RECIPIENTS_SETTING = 'notifications.mailRecipients';

/** D56 (b): the mail password goes only to the server it was entered for (backend NotificationSettings, `sentTo`). */
export const SECRET_DESTINATIONS = {
  'notifications.smtpPassword': ['notifications.smtpHost', 'notifications.smtpPort', 'notifications.smtpSecurity'],
} as const;
