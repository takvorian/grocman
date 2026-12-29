import type { Api } from './api';

/** What calendar (`YYYY-MM-DD`) and clock (`HH:mm:ss`) of the installation show. */
export interface LocalTime {
  date: string;
  time: string;
}

interface Setting {
  key: string;
  value?: unknown;
  defaultValue?: unknown;
}

/**
 * Days and times in the time zone of the installation, which the server names (`general.timeZone`, Q-NF-5). `Intl` only
 * knows the time zones here; how a date looks on a page is written down in formats.ts.
 */
export class InstallationClock {
  private readonly parts: Intl.DateTimeFormat;

  constructor(timeZone: string) {
    this.parts = new Intl.DateTimeFormat('en', { timeZone, hourCycle: 'h23', year: 'numeric', month: '2-digit',
      day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit' });
  }

  static async load(api: Api): Promise<InstallationClock> {
    const settings = await api.get<Setting[]>('/settings');
    const zone = settings.find(({ key }) => key === 'general.timeZone');
    return new InstallationClock(String(zone?.value ?? zone?.defaultValue));
  }

  at(instant: Date): LocalTime {
    const parts = new Map(this.parts.formatToParts(instant).map(({ type, value }) => [type, value]));
    const joined = (names: readonly Intl.DateTimeFormatPartTypes[], separator: string): string =>
      names.map((name) => parts.get(name) ?? '').join(separator);
    return { date: joined(['year', 'month', 'day'], '-'), time: joined(['hour', 'minute', 'second'], ':') };
  }

  today(): string {
    return this.at(new Date()).date;
  }
}
