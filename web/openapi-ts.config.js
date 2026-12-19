import { defineConfig } from '@hey-api/openapi-ts';

/** The generated API client (src/api/generated, committed): `npm run generate:api` after the contract changed. */
export const GENERATED_API_DIRECTORY = 'src/api/generated';

export const apiClientConfig = {
  input: '../backend/openapi/openapi.json',
  plugins: ['@hey-api/client-fetch', '@hey-api/typescript', '@hey-api/sdk'],
  logs: { file: false },
};

export default defineConfig({ ...apiClientConfig, output: { path: GENERATED_API_DIRECTORY } });
