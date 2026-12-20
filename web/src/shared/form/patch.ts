/**
 * W00.7, `common.api.Patch`: the body of a PATCH from the changed fields of a form (`SaveContext.changes`). A field
 * that is not in the changes stays absent (unchanged); a `clearable` field whose new value is an empty text is sent as
 * `null` (clear it). Add `version` yourself: `{ ...patchBody(changes, ['email']), version }`.
 */
export function patchBody<T extends object>(changes: Partial<T>, clearable: readonly (keyof T & string)[] = []):
  Record<string, unknown> {
  return Object.fromEntries(Object.entries(changes).map(([key, value]) => [key,
    clearable.includes(key as keyof T & string) && typeof value === 'string' && value.trim() === '' ? null : value]));
}
