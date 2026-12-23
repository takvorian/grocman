<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, call, type Permission, type PermissionsResponse, type RoleResponse } from '@/api';
import { ROLE_NAME_MAX_LENGTH } from './limits';
import { useDeletion } from '@/shared/composables/deletion';
import {
  FormActions, FormStatus, maxLength, navigateAfterSave, RecordUnavailable, required, useForm, useRecordRefresh,
  useRoutedRecord, type FormState,
} from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { UiButton, UiMessage, UiPageHeader, UiTextField } from '@/shared/ui';
import PermissionMatrix from './PermissionMatrix.vue';
import { UsersRoute } from './routeNames';
import UsersNav from './UsersNav.vue';

/**
 * W24.3: a role – its name and its permissions as a matrix (Q-SEC-5, D22 e). Shipped roles (Q-SEC-6) are marked; the
 * administrator role always has every permission and is shown read-only (D22 c), the other shipped roles can be
 * renamed and changed but not deleted. A change takes effect with the next request of every user holding the role.
 * Without an id in the address the page creates a role. A role that does not exist (any more), or a page whose role or
 * permissions could not be loaded, shows `RecordUnavailable` (W00.7).
 */
interface RoleForm {
  name: string;
  permissions: Permission[];
}

const { t } = useText();
const format = useFormat();
const route = useRoute();
const router = useRouter();
const deletion = useDeletion();
const role = ref<RoleResponse>();
const matrix = ref<PermissionsResponse>();
const editable = computed(() => role.value?.editable ?? true);

const EMPTY: RoleForm = { name: '', permissions: [] };

function toForm(response: RoleResponse): FormState<RoleForm> {
  role.value = response;
  return { values: { name: response.name, permissions: [...response.permissions] }, version: response.version };
}

const record = useRoutedRecord({ idParam: route.params.id, reload: load, onGone: () => form.reset() });
/** Without an id in the address the page creates a role. */
const id = route.params.id === undefined ? undefined : record.id;

/** The permission matrix (once) and the role, if the page edits one. */
async function load(): Promise<void> {
  const loaded = await record.load(() => Promise.all([
    matrix.value ?? call(api.listPermissions()),
    id === undefined ? undefined : call(api.getRole({ path: { id } })),
  ]));
  if (loaded === undefined) {
    return;
  }
  const [permissions, response] = loaded;
  matrix.value = permissions;
  if (response !== undefined) {
    const state = toForm(response);
    form.load(state.values, state.version);
  }
}

const form = useForm({
  id: 'role',
  initial: EMPTY,
  rules: { name: [required(), maxLength(ROLE_NAME_MAX_LENGTH)] },
  labels: { permissions: textKey('web.roles.permissions') },
  unordered: ['permissions'],
  save: (values, { version, changes }) => (id === undefined
    ? call(api.createRole({ body: { name: values.name.trim(), permissions: values.permissions } }))
    : record.guard(() => call(api.updateRole({ path: { id }, body: {
      ...(changes.name === undefined ? {} : { name: changes.name.trim() }),
      ...(changes.permissions === undefined ? {} : { permissions: changes.permissions }),
      version,
    } })))),
  saved: toForm,
  reload: load,
});

/** After a deletion that did not happen, or whose answer was lost: the current role, without losing input. */
const refresh = useRecordRefresh<RoleResponse, RoleForm>({
  routed: record,
  record: role,
  form,
  read: () => call(api.getRole({ path: { id: record.id } })),
  values: (response) => toForm(response).values,
  counts: ({ userCount }) => ({ userCount }),
});

const title = computed(() => {
  if (id === undefined) {
    return t('web.roles.new');
  }
  return role.value === undefined ? t('web.roles.edit') : t('web.roles.editTitle', [role.value.name]);
});
const ready = computed(() => matrix.value !== undefined && (id === undefined || role.value !== undefined));

onMounted(load);

function backToList(): void {
  void router.push({ name: UsersRoute.ROLES });
}

async function submit(): Promise<void> {
  if (await form.submit() !== undefined) {
    await navigateAfterSave(form, router, { name: UsersRoute.ROLES });
  }
}

function removeRole(): void {
  const current = role.value;
  if (current === undefined) {
    return;
  }
  void deletion.remove({ name: current.name, version: form.version.value ?? current.version,
    send: (headers) => call(api.deleteRole({ path: { id: current.id }, headers })),
    done: () => router.push({ name: UsersRoute.ROLES }), refresh });
}
</script>

<template>
  <RecordUnavailable v-if="record.unavailable.value" :record="record" :to="{ name: UsersRoute.ROLES }" />
  <template v-else>
    <UiPageHeader :title="title">
      <template #actions>
        <UiButton v-if="role?.deletable === true" variant="danger" icon="delete" :label="t('web.roles.delete')"
          :disabled="deletion.busy.value" @click="removeRole" />
      </template>
    </UiPageHeader>
    <UsersNav />
    <UiMessage v-if="deletion.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
      @dismiss="deletion.dismiss()">
      {{ deletion.message.value }}
    </UiMessage>
    <p v-if="!ready || matrix === undefined">{{ t('web.roles.loading') }}</p>
    <form v-else class="role-edit" novalidate @submit.prevent="submit">
      <UiMessage v-if="!editable" tone="info">{{ t('web.roles.notEditable') }}</UiMessage>
      <p v-else-if="role?.systemKey !== undefined" class="role-edit__note">{{ t('web.roles.shippedNote') }}</p>
      <p v-if="role !== undefined" class="role-edit__note">{{ t('web.roles.assignedTo', [format.number(role.userCount)]) }}</p>
      <UiTextField v-bind="form.bind('name')" :label="t('web.roles.name')" :readonly="!editable" autocomplete="off" />
      <PermissionMatrix v-bind="form.bind<readonly string[]>('permissions')" :label="t('web.roles.permissions')"
        :matrix="matrix" :disabled="!editable" />
      <FormStatus :form="form" />
      <FormActions v-if="editable" :form="form" @cancel="backToList" />
      <div v-else class="role-edit__back">
        <UiButton variant="secondary" :label="t('web.roles.back')" @click="backToList" />
      </div>
    </form>
  </template>
</template>

<style scoped>
.role-edit {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  max-width: 48rem;
}

.role-edit__note {
  margin: 0;
  color: var(--app-text-muted);
}

.role-edit__back {
  display: flex;
  justify-content: flex-end;
}
</style>
