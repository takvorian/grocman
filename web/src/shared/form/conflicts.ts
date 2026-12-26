import { ApiError, isApiError } from '@/api';

/**
 * W00.7: a taken name comes from the server with its field (409 with `errors`) and needs nothing here. Some conflicts
 * about one value still name no field (`BOOKING_TYPE_ALREADY_ASSIGNED`); the page knows it, so the form shows the
 * message there (and drops it when the field changes), like any field error. `fields` maps the codes to field paths;
 * every other failure is thrown on unchanged. For `useForm`'s `save`:
 * `save: (values) => conflictAtField(call(api.createX(…)), { BOOKING_TYPE_ALREADY_ASSIGNED: 'bookingTypes' })`.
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
