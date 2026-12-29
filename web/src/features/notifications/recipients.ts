import { api, call, type MailRecipientResponse } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useText } from '@/shared/i18n';
import { useReferenceList, type ReferenceList } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';

export interface RecipientChoices {
  readonly users: ReferenceList<MailRecipientResponse>;
  /** The users to choose from; `named`: the ids that are set or chosen, which stay named whatever became of them. */
  readonly options: (named: readonly string[]) => ChoiceOption[];
}

/**
 * FM-N-2, W23.2: the users who can receive mails, by display name, for everybody who may change the setting. Whoever gets no
 * mails, being inactive or without an address, is named so. The server lists all users: an id that is missing belongs to a
 * deleted one. While the users cannot be read, only the own user has a name and the others have their numbers.
 */
export function useRecipientChoices(): RecipientChoices {
  const { t } = useText();
  const session = useSessionStore();
  const users = useReferenceList((signal) => call(api.listMailRecipientChoices({ signal })));

  function known(): readonly MailRecipientResponse[] {
    if (users.records.value !== undefined) {
      return users.records.value;
    }
    return session.user === null ? [] : [{ id: session.user.id, name: session.user.displayName, active: true,
      hasAddress: session.user.email !== undefined }];
  }

  /** Display names are not unique: those of one name are told apart by their numbers. */
  function nameOf({ id, name }: MailRecipientResponse): string {
    return known().some((other) => other.id !== id && other.name === name)
      ? t('web.notificationSettings.recipient.sameName', [name, String(id)]) : name;
  }

  function labelOf(user: MailRecipientResponse): string {
    const name = nameOf(user);
    if (!user.active) {
      return t('web.notificationSettings.recipient.inactive', [name]);
    }
    return user.hasAddress ? name : t('web.notificationSettings.recipient.withoutAddress', [name]);
  }

  function options(named: readonly string[]): ChoiceOption[] {
    const offered = known().filter(({ id, active }) => active || named.includes(String(id)));
    const missing = named.filter((id) => !offered.some((user) => String(user.id) === id));
    return [
      ...offered.map((user) => ({ value: String(user.id), label: labelOf(user) })),
      ...missing.map((id) => ({ value: id, label: users.records.value === undefined
        ? t('web.notificationSettings.recipient.unknown', [id]) : t('web.notificationSettings.recipient.deleted', [id]) })),
    ];
  }

  return { users, options };
}
