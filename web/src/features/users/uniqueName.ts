import { ApiError, isApiError } from '@/api';

/** The server's code for a name that is taken (409 without field). */
const NAME_NOT_UNIQUE = 'NAME_NOT_UNIQUE';

/**
 * W24.1, W24.3: the server answers a taken user or role name with 409 `NAME_NOT_UNIQUE` without a field; the page
 * knows which field it is, so the message is shown there (and leaves it when the field changes).
 */
export async function nameAtField<R>(field: string, request: Promise<R>): Promise<R> {
  try {
    return await request;
  } catch (error) {
    if (isApiError(error) && error.code === NAME_NOT_UNIQUE) {
      throw new ApiError(error.status, error.code, error.detail, [{ field, code: error.code, message: error.detail }]);
    }
    throw error;
  }
}
