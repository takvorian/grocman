<script setup lang="ts">
import { computed } from 'vue';
import { useI18n } from 'vue-i18n';
import { useLanguageStore } from '@/app/stores/language';
import { useSessionStore } from '@/app/stores/session';
import { Select, SelectButton } from '@/shared/ui';

/** W00.3, W01.1: switches all texts and formats at once; signed in, the choice is stored at the user. */
const COMPACT_LIMIT = 3;

const { t } = useI18n();
const language = useLanguageStore();
const session = useSessionStore();

const options = computed(() => language.languages.map((entry) => ({
  code: entry.code,
  name: entry.name,
  short: entry.code.toUpperCase(),
})));
const compact = computed(() => options.value.length <= COMPACT_LIMIT);

async function choose(code: unknown): Promise<void> {
  if (typeof code !== 'string' || code === language.current) {
    return;
  }
  try {
    await session.chooseLanguage(code);
  } catch {
    // The language stays as it was; a later request reports a lost connection or session.
  }
}
</script>

<template>
  <div class="language-switcher">
    <SelectButton
      v-if="compact"
      :model-value="language.current"
      :options="options"
      option-value="code"
      option-label="short"
      :allow-empty="false"
      :aria-label="t('web.login.language')"
      size="small"
      @update:model-value="choose"
    >
      <template #option="{ option }">
        <span :lang="option.code" :title="option.name">
          <span aria-hidden="true">{{ option.short }}</span>
          <span class="visually-hidden">{{ option.name }}</span>
        </span>
      </template>
    </SelectButton>
    <Select
      v-else
      :model-value="language.current"
      :options="options"
      option-value="code"
      option-label="name"
      :aria-label="t('web.login.language')"
      size="small"
      @update:model-value="choose"
    />
  </div>
</template>
