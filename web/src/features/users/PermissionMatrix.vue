<script setup lang="ts">
import { computed } from 'vue';
import type { Permission, PermissionsResponse } from '@/api';
import { enumKey, useText } from '@/shared/i18n';
import { FieldErrors, type FieldMessage } from '@/shared/ui';

/**
 * W24.3, Q-SEC-5, D3, D22 e: the permissions of a role as a matrix – a row per area, a column per kind (read, book,
 * reverse, write, manage), a check box where a permission exists, a dash where none does. A real table: the area heads
 * its row, the kind its column, and each check box is named after its permission, so keyboard and screen reader users
 * know what they change. `disabled` shows a role that cannot be changed (the administrator role) read-only.
 * Bind it like a field: `v-bind="form.bind<string[]>('permissions')"`.
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  matrix: PermissionsResponse;
  disabled?: boolean;
  errors?: readonly FieldMessage[];
}>(), { disabled: false, errors: () => [] });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<readonly string[]>({ required: true });
const { t } = useText();
const errorsId = computed(() => `${props.id}-errors`);

/** A row per area, a cell per kind with the permission of that area and kind, if one exists. */
const rows = computed(() => props.matrix.areas.map((area) => ({
  area: area.area,
  cells: props.matrix.kinds.map((kind) => ({
    kind, permission: area.permissions.find((entry) => entry.kind === kind)?.permission,
  })),
})));

/** The ids of the check boxes: the first one carries the field's id (the form focuses it). */
const allPermissions = computed(() => props.matrix.areas.flatMap((area) => area.permissions.map((entry) => entry.permission)));

function inputId(permission: Permission): string {
  return allPermissions.value[0] === permission ? props.id : `${props.id}-${permission}`;
}

function toggle(permission: Permission, checked: boolean): void {
  const chosen = new Set(value.value);
  if (checked) {
    chosen.add(permission);
  } else {
    chosen.delete(permission);
  }
  value.value = allPermissions.value.filter((entry) => chosen.has(entry));
}

function focusLeft(event: FocusEvent): void {
  const target = event.currentTarget as HTMLElement;
  if (!(event.relatedTarget instanceof Node && target.contains(event.relatedTarget))) {
    emit('blur');
  }
}
</script>

<template>
  <div class="permission-matrix" @focusout="focusLeft">
    <table class="permission-matrix__table" :aria-describedby="errors.length > 0 ? errorsId : undefined">
      <caption class="permission-matrix__caption">{{ label }}</caption>
      <thead>
        <tr>
          <th scope="col">{{ t('web.roles.area') }}</th>
          <th v-for="kind in matrix.kinds" :key="kind" scope="col">{{ t(enumKey('PermissionKind', kind)) }}</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="row in rows" :key="row.area">
          <th scope="row">{{ t(enumKey('PermissionArea', row.area)) }}</th>
          <td v-for="cell in row.cells" :key="cell.kind">
            <template v-if="cell.permission !== undefined">
              <input :id="inputId(cell.permission)" type="checkbox" class="permission-matrix__check"
                :checked="value.includes(cell.permission)" :disabled="disabled"
                :aria-label="t(enumKey('Permission', cell.permission))"
                @change="toggle(cell.permission, ($event.target as HTMLInputElement).checked)">
            </template>
            <template v-else>
              <span aria-hidden="true">–</span>
              <span class="visually-hidden">{{ t('web.roles.notApplicable') }}</span>
            </template>
          </td>
        </tr>
      </tbody>
    </table>
    <FieldErrors :id="errorsId" :errors="errors" />
  </div>
</template>

<style scoped>
.permission-matrix {
  overflow-x: auto;
}

.permission-matrix__table {
  border-collapse: collapse;
  min-width: 100%;
}

.permission-matrix__caption {
  text-align: left;
  font-weight: 600;
  padding-bottom: var(--app-space-2);
}

.permission-matrix__table th,
.permission-matrix__table td {
  padding: var(--app-space-2) var(--app-space-3);
  border-bottom: 1px solid var(--app-border);
  text-align: center;
}

.permission-matrix__table th[scope='row'],
.permission-matrix__table thead th:first-child {
  text-align: left;
  font-weight: normal;
}

.permission-matrix__table thead th {
  font-size: 0.8125rem;
  color: var(--app-text-muted);
}

.permission-matrix__check {
  width: 1.125rem;
  height: 1.125rem;
  accent-color: var(--app-selected);
}

.permission-matrix__check:focus-visible {
  outline: 2px solid var(--app-focus);
  outline-offset: 2px;
}
</style>
