import type { SystemInfoResponse } from '@/api';
import type { useFormat } from '@/shared/format';
import type { Translate } from '@/shared/i18n';

/** One line of the system information: its label, its value as shown and as copied. */
export interface SystemInfoLine {
  label: string;
  value: string;
  copied: string;
}

/** The fraction of a second of an ISO instant (`.123456`): not needed in a support request. */
const FRACTION_OF_SECOND = /\.\d+(?=Z$)/;

/** An ISO instant to the second (`2026-12-18T11:30:00Z`). */
export function isoToTheSecond(instant: string): string {
  return instant.replace(FRACTION_OF_SECOND, '');
}

function line(label: string, value: string, copied = value): SystemInfoLine {
  return { label, value, copied };
}

/**
 * The system information in the current language, in the order shown and copied (FM-SET "System"). The server time
 * is shown to the second with the installation's time zone; the copy adds the ISO instant, so that it is clear in
 * any time zone.
 */
export function systemInfoLines(info: SystemInfoResponse, t: Translate, format: ReturnType<typeof useFormat>):
  SystemInfoLine[] {
  const serverTime = format.preciseDateTime(info.serverTime);
  return [
    line(t('web.settings.system.version'), info.version),
    line(t('web.settings.system.database'),
      t('web.settings.system.databaseValue', [info.databaseProduct, info.databaseVersion])),
    line(t('web.settings.system.serverTime'), serverTime,
      t('web.settings.system.serverTimeValue', [serverTime, isoToTheSecond(info.serverTime)])),
    line(t('web.settings.system.timeZone'), info.defaultTimeZone),
  ];
}

/** The text for a support request: a heading, the lines and the browser (no secret: nothing of it is one). */
export function systemInfoText(lines: readonly SystemInfoLine[], t: Translate, browser: string): string {
  return [t('web.settings.system.copyHeading'), ...lines.map((entry) => `${entry.label}: ${entry.copied}`),
    `${t('web.settings.system.browser')}: ${browser}`].join('\n');
}
