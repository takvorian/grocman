import { screen } from '@testing-library/vue';
import type { UserEvent } from '@testing-library/user-event';
import { attributeSet } from './events';
import { jsonResponse, type FakeServer } from './fakeServer';

const CODES = { Deutsch: 'de', English: 'en' } as const;

/**
 * Switches the language in the header (or on the sign-in page), as the user does, and waits until the page has it; `place` on
 * a page that has the switch twice (the profile).
 */
export async function switchLanguage(server: FakeServer, user: UserEvent, name: keyof typeof CODES,
  place: Pick<typeof screen, 'getByRole'> = screen): Promise<void> {
  server.on('PATCH', '/api/v1/me', async (request) => {
    const { language } = await request.json() as { language: string };
    if (server.user === null) {
      throw new Error('nobody is signed in');
    }
    server.user = { ...server.user, language, version: server.user.version + 1 };
    return jsonResponse(server.user);
  });
  await user.click(place.getByRole('radio', { name }));
  await attributeSet(document.documentElement, 'lang', CODES[name]);
}
