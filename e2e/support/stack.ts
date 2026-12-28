import { fileURLToPath } from 'node:url';

/** The application of deploy/docker-compose.e2e.yml; scripts/e2e.sh sets the variable when the port differs. */
export const BASE_URL = process.env.GROCMAN_E2E_URL ?? 'http://127.0.0.1:18090';

/** The interface of the mail catcher of the stack, on localhost as well. */
export const MAIL_URL = process.env.GROCMAN_E2E_MAIL_URL ?? 'http://127.0.0.1:18091';

/** The browser asks for English, so pages are English until a user with another language signs in. */
export const BROWSER_LOCALE = 'en-GB';

/** GROCMAN_INSTALL_LANGUAGE of the Compose file: the language in which shipped units and label formats are named. */
export const INSTALLATION_LANGUAGE = 'en';

/** The currency of a fresh installation (Q-NF-5). */
export const CURRENCY = 'EUR';

/**
 * The bootstrap administrator: `initialPassword` is the throw-away value of the Compose file, `password` the one the
 * set-up chooses in the forced password change.
 */
export const ADMINISTRATOR = {
  username: 'admin',
  initialPassword: 'e2e-initial-password',
  password: 'e2e-chosen-password',
} as const;

/** The administrator's web session, written by tests/administrator.setup.ts. */
export const ADMINISTRATOR_SESSION = fileURLToPath(new URL('../.auth/administrator.json', import.meta.url));
