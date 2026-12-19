<script setup lang="ts">
import { computed } from 'vue';
import { ErrorCode, isApiError } from '@/api';
import { useLanguageStore } from '@/app/stores/language';
import { useNoticeStore } from '@/app/stores/notices';
import { useSessionStore } from '@/app/stores/session';
import { textKey, useText } from '@/shared/i18n';
import { UiSegmented, UiSelect, type ChoiceOption } from '@/shared/ui';

/**
 * W00.3, W01.1: switches all texts and formats at once; signed in, the choice is stored at the user. F2: if loading
 * the texts or saving the choice fails, nothing changes and a message says so.
 */
const COMPACT_LIMIT = 3;
/** Failures that need no message here: a cancelled request, or an ended session (the sign-in page follows). */
const SILENT = [ErrorCode.ABORTED, ErrorCode.UNAUTHENTICATED];

const { t } = useText();
const language = useLanguageStore();
const session = useSessionStore();
const notices = useNoticeStore();

const options = computed<ChoiceOption[]>(() => language.languages.map((entry) => ({
  value: entry.code,
  label: entry.name,
  short: entry.code.toUpperCase(),
  lang: entry.code,
})));
const compact = computed(() => options.value.length <= COMPACT_LIMIT);

async function choose(code: string): Promise<void> {
  if (code === language.current) {
    return;
  }
  try {
    await session.chooseLanguage(code);
  } catch (error) {
    if (!SILENT.some((silent) => isApiError(error, silent))) {
      notices.show(textKey('web.login.languageFailed'));
    }
  }
}
</script>

<template>
  <div class="language-switcher">
    <UiSegmented
      v-if="compact"
      :model-value="language.current"
      :options="options"
      :label="t('web.login.language')"
      @update:model-value="choose"
    />
    <UiSelect
      v-else
      :model-value="language.current"
      :options="options"
      :label="t('web.login.language')"
      @update:model-value="choose"
    />
  </div>
</template>
