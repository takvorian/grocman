/**
 * The only entry point features use for the server (CLAUDE.md, web conventions): `call(api.me())`.
 * The operations and types are generated from backend/openapi/openapi.json (npm run generate:api).
 */
export * as api from './generated/sdk.gen';
export type * from './generated/types.gen';
export {
  call, callConditional, callForText, configureApi, DEFAULT_REQUEST_TIMEOUT_MS, ifMatch, requestTimeout, type ApiEvents,
  type ApiSettings, type TextResult,
} from './client';
export { ApiError, ErrorCode, isApiError } from './errors';
export { fileUrl } from './files';
export { PERMISSIONS, type Permission } from './permissions';
