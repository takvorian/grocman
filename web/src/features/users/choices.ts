import { computed, ref, type ComputedRef, type Ref } from 'vue';
import { api, call, type RoleResponse } from '@/api';
import { useLanguageStore } from '@/app/stores/language';
import type { ChoiceOption } from '@/shared/ui';

/** API-C-4: the largest page; a household has a handful of roles, so all of them come in one request. */
const ALL = 500;

/** Every role, sorted by name (the choices of a user's roles, W24.1). */
export async function loadRoles(): Promise<RoleResponse[]> {
  return (await call(api.listRoles({ query: { size: ALL, sort: ['name,asc'] } }))).content;
}

/** The roles as choices of a multi-select: value = id as text (UiMultiSelect works with strings). */
export function roleOptions(roles: Ref<readonly RoleResponse[]>): ComputedRef<ChoiceOption[]> {
  return computed(() => roles.value.map((role) => ({ value: String(role.id), label: role.name })));
}

/** W24.1: the languages a user may get: the active ones, each named in its own language. */
export function useLanguageOptions(): ComputedRef<ChoiceOption[]> {
  const language = useLanguageStore();
  return computed(() => language.languages.filter((entry) => entry.active)
    .map((entry) => ({ value: entry.code, label: entry.name, lang: entry.code })));
}

/** The name of a language code for a list cell; an unknown code stays as it is. */
export function useLanguageName(): (code: string | undefined) => string | undefined {
  const language = useLanguageStore();
  return (code) => (code === undefined ? undefined
    : language.languages.find((entry) => entry.code === code)?.name ?? code);
}

/** The roles of the page, loaded once in `onMounted`. */
export function useRoles(): { roles: Ref<RoleResponse[]>; options: ComputedRef<ChoiceOption[]>; load(): Promise<void> } {
  const roles = ref<RoleResponse[]>([]);
  return {
    roles,
    options: roleOptions(roles),
    load: async () => {
      roles.value = await loadRoles();
    },
  };
}
