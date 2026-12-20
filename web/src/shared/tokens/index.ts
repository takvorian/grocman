/**
 * Q-SEC-3: the access tokens of a user, shown and managed alike by the user administration (W24.2) and the own profile
 * (W23.5): `<AccessTokens :source view-key="…" />` with a `TokenSource` of the endpoints of each place.
 */
export { default as AccessTokens } from './AccessTokens.vue';
export { endOfDay, isExpired, type TokenSource } from './tokens';
