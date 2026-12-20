import type { SystemInfoResponse } from '@/api';
import type { useFormat } from '@/shared/format';
import type { Translate } from '@/shared/i18n';

/** One line of the system information: its label and its value as shown (and copied). */
export interface SystemInfoLine {
  label: string;
  value: string;
}

/** The system information in the current language, in the order shown and copied (FM-SET "System"). */
export function systemInfoLines(info: SystemInfoResponse, t: Translate, format: ReturnType<typeof useFormat>):
  SystemInfoLine[] {
  return [
    { label: t('web.settings.system.version'), value: info.version },
    { label: t('web.settings.system.database'),
      value: t('web.settings.system.databaseValue', [info.databaseProduct, info.databaseVersion]) },
    { label: t('web.settings.system.serverTime'),
      value: t('web.settings.system.serverTimeValue', [format.dateTime(info.serverTime), info.serverTime]) },
    { label: t('web.settings.system.timeZone'), value: info.defaultTimeZone },
  ];
}
