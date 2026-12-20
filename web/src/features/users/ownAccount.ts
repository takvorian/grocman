import { ErrorCode, isApiError, type Permission, type RoleResponse } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { confirm, type ConfirmationRequest } from '@/shared/composables/confirmation';
import { textKey } from '@/shared/i18n';

/** The permission that opens the user administration (W24): without it the administrator has no more access. */
const ADMINISTRATION: Permission = 'USER_ADMIN';

/** A question about the own account: what the change means for the one who makes it. */
function question(title: ConfirmationRequest['title'], message: ConfirmationRequest['message'],
  action: ConfirmationRequest['confirm'] = textKey('web.users.self.continue')): ConfirmationRequest {
  return { title, message, confirm: action, cancel: textKey('web.confirm.cancel'), destructive: true };
}

export interface OwnAccount {
  /** Whether the user shown is the signed-in user. */
  isSelf(userId: number): boolean;
  /**
   * After a change of a user: when it is the signed-in user, the session reads the user again, so that the user menu
   * and the permissions (navigation, route guards) are current. `false` when the change ended the own session (the
   * application then leads to the sign-in): the page must not navigate any more.
   */
  follow(userId: number): Promise<boolean>;
  /** Before a save of the own account that deactivates it or gives up the user administration: asks; `true` = go on. */
  confirmChange(userId: number, change: { deactivates: boolean; roleIds: readonly number[] },
    roles: readonly RoleResponse[]): Promise<boolean>;
  /** Before deleting, setting or removing the password of the own account (the session ends): asks; `true` = go on. */
  confirmDelete(userId: number): Promise<boolean>;
  confirmPasswordChange(userId: number): Promise<boolean>;
}

/**
 * W24.1, W24.4: an administrator may edit the own account in the user administration. What ends the own session
 * (deactivating, deleting, a password set or removed by an administrator, D15) or the own access to this page
 * (no role with "manage users" left) is asked first and said in the question; after every change of the own account
 * the session follows the server.
 */
export function useOwnAccount(): OwnAccount {
  const session = useSessionStore();
  const isSelf = (userId: number) => session.user?.id === userId;

  async function follow(userId: number): Promise<boolean> {
    if (!isSelf(userId)) {
      return true;
    }
    try {
      await session.refresh();
    } catch (error) {
      if (!isApiError(error) || error.code !== ErrorCode.UNAUTHENTICATED) {
        throw error;
      }
    }
    return session.signedIn;
  }

  function confirmChange(userId: number, change: { deactivates: boolean; roleIds: readonly number[] },
    roles: readonly RoleResponse[]): Promise<boolean> {
    if (!isSelf(userId)) {
      return Promise.resolve(true);
    }
    if (change.deactivates) {
      return confirm(question(textKey('web.users.self.deactivateTitle'), textKey('web.users.self.deactivateMessage'),
        textKey('web.users.self.deactivate')));
    }
    const keepsAdministration = roles.some((role) => change.roleIds.includes(role.id)
      && role.permissions.includes(ADMINISTRATION));
    return keepsAdministration ? Promise.resolve(true)
      : confirm(question(textKey('web.users.self.administrationTitle'), textKey('web.users.self.administrationMessage')));
  }

  return {
    isSelf,
    follow,
    confirmChange,
    confirmDelete: (userId) => (isSelf(userId)
      ? confirm(question(textKey('web.users.self.deleteTitle'), textKey('web.users.self.deleteMessage')))
      : Promise.resolve(true)),
    confirmPasswordChange: (userId) => (isSelf(userId)
      ? confirm(question(textKey('web.users.self.passwordTitle'), textKey('web.users.self.passwordMessage')))
      : Promise.resolve(true)),
  };
}
