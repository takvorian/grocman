import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';

/** The test-only feature with three lists, one edit page and one editable table (never part of the build: it lives in src/test). */
export const demoFeature = defineFeature({
  name: 'demo',
  routes: [
    { path: 'demo', name: 'demoList', component: () => import('./DemoListView.vue'),
      meta: { titleKey: textKey('web.demo.title') } },
    { path: 'demo/fields', name: 'demoFields', component: () => import('./DemoFieldsView.vue'),
      meta: { titleKey: textKey('web.demo.edit') } },
    { path: 'demo/grid', name: 'demoGrid', component: () => import('./DemoGridView.vue'),
      meta: { titleKey: textKey('web.demo.title') } },
    { path: 'demo/nested', name: 'demoNested', component: () => import('./DemoNestedView.vue'),
      meta: { titleKey: textKey('web.demo.title') } },
    { path: 'demo/served', name: 'demoServed', component: () => import('./DemoServedView.vue'),
      meta: { titleKey: textKey('web.demo.title') } },
    { path: 'demo/:id', name: 'demoEdit', component: () => import('./DemoEditView.vue'),
      meta: { titleKey: textKey('web.demo.edit') } },
  ],
});
