import { ApiError, isApiError } from '@/api';

/**
 * W00.7: the server answers a value that another record already has with a 409 without field (`NAME_NOT_UNIQUE`); the
 * page knows the field, so the form shows the message there (and drops it when the field changes), like any field
 * error. `fields` maps the codes to field paths; every other failure is thrown on unchanged. For `useForm`'s `save`:
 * `save: (values) => conflictAtField(call(api.createX(…)), { NAME_NOT_UNIQUE: 'name' })`.
 */
export async function conflictAtField<T>(request: Promise<T>, fields: Readonly<Record<string, string>>): Promise<T> {
  try {
    return await request;
  } catch (error) {
    const field = isApiError(error) && Object.hasOwn(fields, error.code) ? fields[error.code] : undefined;
    if (!isApiError(error) || field === undefined || error.fieldErrors.length > 0) {
      throw error;
    }
    throw new ApiError(error.status, error.code, error.detail, [{ field, code: error.code, message: error.detail }]);
  }
}
