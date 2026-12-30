import { describe, expect, it } from 'vitest';
import { stepStates, STEPS, type FlowFacts } from './steps';

const NOTHING: FlowFacts = { isConfigured: false, isRefused: false, hasScope: true, hasPreview: false, isRunning: false, hasEnded: false };
const CONFIGURED = { ...NOTHING, isConfigured: true };

describe('the way of an import (W26.1)', () => {
  it.each<[string, FlowFacts, string]>([
    ['nothing is saved', NOTHING, 'current waiting waiting waiting'],
    ['the connection is saved', CONFIGURED, 'done current waiting waiting'],
    ['the check failed', { ...CONFIGURED, isRefused: true }, 'current waiting waiting waiting'],
    ['nothing is chosen', { ...CONFIGURED, hasScope: false }, 'current waiting waiting waiting'],
    ['there is a preview', { ...CONFIGURED, hasPreview: true }, 'done done current waiting'],
    ['the import started from it runs', { ...CONFIGURED, hasPreview: true, isRunning: true }, 'done done current waiting'],
    ['somebody else imports', { ...NOTHING, isRunning: true }, 'waiting waiting current waiting'],
    ['the import has ended', { ...CONFIGURED, hasEnded: true }, 'done waiting waiting current'],
    ['the import failed and its preview still holds', { ...CONFIGURED, hasEnded: true, hasPreview: true }, 'done done current done'],
  ])('W26.1: %s', (_case, facts, expected) => {
    const states = stepStates(facts);
    expect(STEPS.map((step) => states[step]).join(' ')).toBe(expected);
    expect(Object.values(states).filter((state) => state === 'current')).toHaveLength(1);
  });
});
