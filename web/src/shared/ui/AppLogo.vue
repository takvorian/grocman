<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
/** The GrocMan logo (Planung/skizzen/logo.svg); decorative, the name is always written next to it. */
defineProps<{ size?: number }>();
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <svg v-bind="passed"
    class="app-logo"
    xmlns="http://www.w3.org/2000/svg"
    viewBox="0 0 120 120"
    :width="size ?? 48"
    :height="size ?? 48"
    aria-hidden="true"
    focusable="false"
  >
    <defs>
      <mask id="app-logo-mouth">
        <rect width="120" height="120" fill="#fff" />
        <polygon points="62,68 124,38 124,98" fill="#000" />
      </mask>
    </defs>
    <path
      d="M60 22 C56 12 50 7 44 5 M60 22 C61 11 66 6 72 4 M60 22 C60 14 60 9 59 3"
      fill="none" stroke="#4c9a2a" stroke-width="4" stroke-linecap="round"
    />
    <g mask="url(#app-logo-mouth)">
      <path
        d="M60 18 C70 30 104 40 104 72 C104 98 84 112 60 112 C36 112 16 98 16 72 C16 40 50 30 60 18 Z"
        fill="#f3c623" stroke="#b8860b" stroke-width="3" stroke-linejoin="round"
      />
      <path d="M60 24 C46 40 34 54 34 76 C34 92 42 102 52 108" fill="none" stroke="#d9a514" stroke-width="2.5" stroke-linecap="round" />
      <path d="M60 24 C58 44 54 60 54 80 C54 94 56 104 60 110" fill="none" stroke="#d9a514" stroke-width="2.5" stroke-linecap="round" />
      <circle cx="66" cy="46" r="5.5" fill="#2b2333" />
    </g>
    <path d="M52 112 L49 118 M60 112 L60 119 M68 112 L71 118" stroke="#b8860b" stroke-width="2.5" stroke-linecap="round" />
    <circle cx="98" cy="68" r="4" fill="#7a3e8e" />
    <circle cx="114" cy="68" r="4" fill="#7a3e8e" />
  </svg>
</template>
