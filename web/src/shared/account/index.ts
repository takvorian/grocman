/**
 * The user account parts that the user administration (W24) and the own profile (W23.5) share: the access tokens of a
 * user (Q-SEC-3: `<AccessTokens :source view-key="…" />` with a `TokenSource` of the endpoints of each place) and the
 * column limits, the repeated password and the password rules (D13) of the account.
 */
export { default as AccessTokens } from './AccessTokens.vue';
export { DISPLAY_NAME_MAX_LENGTH, EMAIL_MAX_LENGTH } from './limits';
export { sameAs, usePasswordRules } from './passwords';
export { endOfDay, isExpired, type TokenSource } from './tokens';
