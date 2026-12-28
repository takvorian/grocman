import { computed, type ComputedRef } from 'vue';
import { api, call, type UserResponse } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useText } from '@/shared/i18n';
import { loadAllPages } from '@/shared/list';
import { useReferenceList, type ReferenceList } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';

type Recipient = Pick<UserResponse, 'id' | 'username' | 'displayName' | 'email' | 'active'>;

function loadAllUsers(signal: AbortSignal): Promise<Recipient[]> {
  return loadAllPages((paging) => call(api.listUsers({ query: { ...paging, sort: ['displayName,asc'] }, signal })));
}

export interface RecipientChoices {
  readonly users: ReferenceList<Recipient>;
  readonly mayReadUsers: ComputedRef<boolean>;
  /** The users to choose from; `named`: the ids that are set or chosen, which stay named whatever became of them. */
  readonly options: (named: readonly string[]) => ChoiceOption[];
}

/**
 * FM-N-2, W23.2: the users who can receive mails, by name. Only USER_ADMIN may read the users: who lacks it sees the own
 * user by name and the others by their numbers, and can take them off the list.
 */
export function useRecipientChoices(): RecipientChoices {
  const { t } = useText();
  const session = useSessionStore();
  const mayReadUsers = computed(() => session.holdsAny(['USER_ADMIN']));
  const users = useReferenceList((signal) => (mayReadUsers.value ? loadAllUsers(signal) : Promise.resolve([])));
  const isWholeList = computed(() => mayReadUsers.value && users.records.value !== undefined);

  function known(): readonly Recipient[] {
    if (isWholeList.value) {
      return users.records.value ?? [];
    }
    return session.user === null ? [] : [{ ...session.user, active: true }];
  }

  function labelOf({ displayName, username, email, active }: Recipient): string {
    if (!active) {
      return t('web.notificationSettings.recipient.inactive', [displayName, username]);
    }
    return email === undefined ? t('web.notificationSettings.recipient.withoutAddress', [displayName, username])
      : t('web.notificationSettings.recipient.named', [displayName, username, email]);
  }

  function options(named: readonly string[]): ChoiceOption[] {
    const offered = known().filter(({ id, active }) => active || named.includes(String(id)));
    const missing = named.filter((id) => !offered.some((user) => String(user.id) === id));
    return [
      ...offered.map((user) => ({ value: String(user.id), label: labelOf(user) })),
      ...missing.map((id) => ({ value: id, label: isWholeList.value
        ? t('web.notificationSettings.recipient.deleted', [id]) : t('web.notificationSettings.recipient.unknown', [id]) })),
    ];
  }

  return { users, mayReadUsers, options };
}
