import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import { ApiError } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { renderApp, settle } from '@/test/app';
import { testUser } from '@/test/fakeServer';
import { textKey, type TextKey } from '@/shared/i18n';
import { reportError } from './errorReporting';

const UNEXPECTED = 'Something went wrong. Please try again.';

/** A page whose button fails the way a feature might: a thrown error or a promise nobody awaits. */
function failingFeature(failure: () => unknown) {
  const Page = defineComponent({
    setup: () => () => h('button', { type: 'button', onClick: failure }, 'fail'),
  });
  return defineFeature({ name: 'failing', routes: [{ path: 'failing', name: 'failing', component: Page }] });
}

function silenceConsole() {
  return vi.spyOn(console, 'error').mockImplementation(() => undefined);
}

describe('global error display (H6)', () => {
  it('H6: an error thrown in a component shows one translated message; the page stays', async () => {
    const log = silenceConsole();
    await renderApp('/failing', { user: testUser(), features: [...FEATURES, failingFeature(() => {
      throw new Error('bug');
    })] });
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'fail' }));
    await user.click(screen.getByRole('button', { name: 'fail' }));

    expect(await screen.findAllByText(UNEXPECTED)).toHaveLength(1);
    expect(screen.getByRole('button', { name: 'fail' })).toBeInTheDocument();
    expect(log).toHaveBeenCalled();
  });

  it('H6: a rejected promise nobody awaited is shown too', async () => {
    silenceConsole();
    await renderApp('/', { user: testUser() });
    const event = new Event('unhandledrejection', { cancelable: true }) as PromiseRejectionEvent;
    Object.assign(event, { reason: new Error('lost') });
    window.dispatchEvent(event);
    await settle();
    expect(await screen.findByText(UNEXPECTED)).toBeInTheDocument();
    expect(event.defaultPrevented).toBe(true);
  });

  it('H6: a lost connection says so; aborted requests and session answers show nothing', () => {
    silenceConsole();
    const shown: TextKey[] = [];
    const notices = { show: (key: TextKey) => shown.push(key) };
    reportError(ApiError.network(), notices);
    reportError(ApiError.timeout(), notices); // a server that does not answer is shown like a lost connection
    reportError(ApiError.aborted(), notices);
    reportError(new ApiError(401, 'UNAUTHENTICATED', 'Sign in.'), notices);
    reportError(new ApiError(403, 'PASSWORD_CHANGE_REQUIRED', 'Change it.'), notices);
    reportError('a string', notices);
    expect(shown).toEqual([textKey('web.login.system.unreachable'), textKey('web.login.system.unreachable'),
      textKey('web.login.system.unexpected')]);
  });
});
