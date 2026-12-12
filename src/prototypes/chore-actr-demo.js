'use strict';

const { scoreChore } = require('./chore-actr');

const DAY_MS = 24 * 60 * 60 * 1000;
const NOW = Date.parse('2026-12-12T12:00:00Z');

function daysAgo(days) {
  return NOW - days * DAY_MS;
}

const chores = [
  { name: 'Make bed', completions: Array.from({ length: 10 }, (_, i) => daysAgo(i)) },
  { name: 'Homework', completions: [daysAgo(0), daysAgo(1)] },
  { name: 'Take out trash', completions: [daysAgo(2), daysAgo(5), daysAgo(8)] },
  { name: 'Practice piano', completions: [daysAgo(4), daysAgo(6), daysAgo(9), daysAgo(12), daysAgo(14)] },
  { name: 'Clean room', completions: [daysAgo(9)] },
  { name: 'Water plants', completions: [] },
];

const report = chores.map((chore) => {
  const score = scoreChore(chore, NOW);
  return {
    name: chore.name,
    completions: chore.completions.length,
    baseLevel: Number(score.baseLevel.toFixed(3)),
    glow: Number(score.glow.toFixed(3)),
    needsAttention: score.needsAttention,
  };
});

console.log(JSON.stringify({ now: new Date(NOW).toISOString(), chores: report }, null, 2));
