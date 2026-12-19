import type { Feature } from './feature';

/** Every `src/features/<name>/feature.ts`, found at build time: a new feature needs no change here. */
const modules = import.meta.glob<{ default: Feature }>('../../features/*/feature.ts', { eager: true });

export const FEATURES: readonly Feature[] = Object.values(modules).map((module) => module.default);
