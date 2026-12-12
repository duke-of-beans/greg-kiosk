'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');

const {
  baseLevelActivation,
  glowFromBaseLevel,
  scoreChore,
} = require('./chore-actr');

const DAY_MS = 24 * 60 * 60 * 1000;
const NOW = Date.parse('2026-12-12T12:00:00Z');

function daysAgo(days) {
  return NOW - days * DAY_MS;
}

function closeTo(actual, expected, epsilon = 1e-9) {
  assert.ok(
    Math.abs(actual - expected) < epsilon,
    `expected ${actual} to be within ${epsilon} of ${expected}`,
  );
}

test('base-level activation matches the hand-computed sum for two completions', () => {
  const activation = baseLevelActivation([daysAgo(1), daysAgo(3)], NOW);
  closeTo(activation, Math.log(1 + Math.pow(3, -0.5)));
});

test('decay exponent is configurable', () => {
  const activation = baseLevelActivation([daysAgo(1), daysAgo(3)], NOW, {
    decay: 1,
  });
  closeTo(activation, Math.log(1 + 1 / 3));
});

test('an empty history has no activation and zero glow', () => {
  const result = scoreChore({ completions: [] }, NOW);
  assert.equal(result.baseLevel, -Infinity);
  assert.equal(result.glow, 0);
  assert.equal(result.needsAttention, true);
  assert.equal(result.completions, 0);
});

test('a fresh completion glows brightly and does not need attention', () => {
  const result = scoreChore({ completions: [NOW] }, NOW);
  assert.ok(result.glow > 0.9, `expected bright glow, got ${result.glow}`);
  assert.equal(result.needsAttention, false);
  assert.equal(result.completions, 1);
});

test('a neglected chore dims below the attention threshold', () => {
  const recent = scoreChore({ completions: [daysAgo(1)] }, NOW);
  const stale = scoreChore({ completions: [daysAgo(10)] }, NOW);
  assert.ok(stale.glow < recent.glow);
  assert.ok(stale.glow < 0.35, `expected dim glow, got ${stale.glow}`);
  assert.equal(stale.needsAttention, true);
  assert.equal(recent.needsAttention, false);
});

test('glow decreases as time passes with no new completion', () => {
  const history = [daysAgo(8), daysAgo(2)];
  const today = scoreChore({ completions: history }, NOW);
  const later = scoreChore({ completions: history }, NOW + 5 * DAY_MS);
  assert.ok(later.glow < today.glow);
});

test('repeated completions glow more than a single one at the same recency', () => {
  const single = scoreChore({ completions: [daysAgo(2)] }, NOW);
  const repeated = scoreChore({ completions: [daysAgo(2), daysAgo(3)] }, NOW);
  assert.ok(repeated.glow > single.glow);
});

test('the attention threshold can be overridden', () => {
  const result = scoreChore({ completions: [NOW] }, NOW, {
    attentionThreshold: 0.95,
  });
  assert.equal(result.needsAttention, true);
});

test('unparseable completion timestamps are ignored', () => {
  const result = scoreChore({ completions: ['not-a-date', daysAgo(2)] }, NOW);
  assert.equal(result.completions, 2);
  const activation = baseLevelActivation(['not-a-date', daysAgo(2)], NOW);
  closeTo(activation, Math.log(Math.pow(2, -0.5)));
});

test('glow stays within 0 and 1 for extreme histories', () => {
  const ancient = glowFromBaseLevel(-Infinity);
  const dense = glowFromBaseLevel(baseLevelActivation(
    Array.from({ length: 500 }, (_, i) => daysAgo(i * 0.01)),
    NOW,
  ));
  assert.equal(ancient, 0);
  assert.ok(dense > 0 && dense <= 1);
});
