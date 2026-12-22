<script setup lang="ts">
import { ref, useId } from 'vue';
import { ErrorCode, isApiError, type AccessTokenResponse } from '@/api';
import { confirm } from '@/shared/composables/confirmation';
import { rememberFocus } from '@/shared/composables/focusReturn';
import { installationTimeZone } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import { UiButton, type MenuEntry } from '@/shared/ui';
import TokenCreateDialog from './TokenCreateDialog.vue';
import { isExpired, lastValidDay, type TokenSource } from './tokens';

/**
 * W24.2, W23.5, Q-SEC-3: the access tokens of one user – label, created, last use, expiry – with "create" (shown once,
 * TokenCreateDialog) and "revoke" (after a question; no version, D14). The same component serves the administrator's
 * view of a user and the own profile; `viewKey` is the literal key of the remembered list of each place.
 */
const props = defineProps<{ source: TokenSource; viewKey: string }>();
const { t } = useText();
const headingId = useId();
const creating = ref(false);

const columns = listColumns<AccessTokenResponse>()([
  { key: 'name', label: textKey('web.users.tokens.name'), value: (token) => token.name, sortField: 'name',
    hideable: false },
  { key: 'createdAt', label: textKey('web.users.tokens.createdAt'), type: 'dateTime',
    value: (token) => token.createdAt, sortField: 'createdAt' },
  { key: 'lastUsedAt', label: textKey('web.users.tokens.lastUsedAt'), type: 'dateTime',
    value: (token) => token.lastUsedAt, sortField: 'lastUsedAt' },
  // the last day on which the token works, as it was chosen (valid until the end of that day), in the list and the CSV
  { key: 'expiresAt', label: textKey('web.users.tokens.validUntil'), type: 'date',
    value: (token) => (token.expiresAt === undefined ? undefined : lastValidDay(installationTimeZone.value, token.expiresAt)),
    sortField: 'expiresAt' },
]);

/** Q-UX-1: the row goes with the token; the focus then goes to the list. */
async function revoke(token: AccessTokenResponse): Promise<void> {
  const restoreFocus = rememberFocus();
  try {
    await askAndRevoke(token);
  } finally {
    await restoreFocus();
  }
}

async function askAndRevoke(token: AccessTokenResponse): Promise<void> {
  const confirmed = await confirm({
    title: textKey('web.users.tokens.revokeTitle'),
    message: textKey('web.users.tokens.revokeMessage'),
    args: [token.name],
    confirm: textKey('web.users.tokens.revokeConfirm'),
    cancel: textKey('web.confirm.cancel'),
    destructive: true,
  });
  if (!confirmed) {
    return;
  }
  try {
    await props.source.revoke(token.id);
  } catch (error) {
    if (!isApiError(error, ErrorCode.NOT_FOUND)) { // revoked elsewhere meanwhile: gone all the same
      throw error;
    }
  }
  await list.reload();
}

const list = useListView({
  viewKey: props.viewKey,
  title: textKey('web.users.tokens.title'),
  columns,
  rowKey: (token) => token.id,
  defaultSort: { field: 'createdAt', direction: 'desc' },
  rowActions: (token): MenuEntry[] => [
    { kind: 'action', id: 'revoke', label: t('web.users.tokens.revoke'), icon: 'delete', select: () => void revoke(token) },
  ],
  load: (query, signal) => props.source.list(pageParams(query), signal, listHeaders(query)),
});

function created(): void {
  void list.reload({ toFirstPage: true });
}
</script>

<template>
  <section class="access-tokens" :aria-labelledby="headingId">
    <div class="access-tokens__header">
      <h2 :id="headingId" class="access-tokens__title">{{ t('web.users.tokens.title') }}</h2>
      <UiButton icon="add" :label="t('web.users.tokens.create')" variant="secondary" @click="creating = true" />
    </div>
    <p class="access-tokens__intro">{{ t('web.users.tokens.intro') }}</p>
    <DataTable :list="list">
      <template #cell-lastUsedAt="{ text }">{{ text === '' ? t('web.users.tokens.neverUsed') : text }}</template>
      <template #cell-expiresAt="{ row, text }">
        <template v-if="text === ''">{{ t('web.users.tokens.never') }}</template>
        <template v-else-if="isExpired(row.expiresAt)">{{ t('web.users.tokens.expired', [text]) }}</template>
        <template v-else>{{ text }}</template>
      </template>
    </DataTable>
    <TokenCreateDialog :open="creating" :source="source" @close="creating = false" @created="created" />
  </section>
</template>

<style scoped>
.access-tokens {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.access-tokens__header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-3);
}

.access-tokens__title {
  margin: 0;
  font-size: 1.125rem;
}

.access-tokens__intro {
  margin: 0;
  color: var(--app-text-muted);
}
</style>
