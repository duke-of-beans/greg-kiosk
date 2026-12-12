'use strict';

const DAY_MS = 24 * 60 * 60 * 1000;

const DEFAULTS = Object.freeze({
  decay: 0.5,
  ageFloorDays: 1 / 1440,
  glowCenter: 0,
  glowScale: 1.5,
  attentionThreshold: 0.35,
});

function toMillis(value) {
  if (value instanceof Date) return value.getTime();
  if (typeof value === 'number') return value;
  if (typeof value === 'string') return Date.parse(value);
  return NaN;
}

function baseLevelActivation(completions, now = Date.now(), options = {}) {
  if (!Array.isArray(completions)) {
    throw new TypeError('completions must be an array of timestamps');
  }

  const decay = options.decay ?? DEFAULTS.decay;
  const ageFloorDays = options.ageFloorDays ?? DEFAULTS.ageFloorDays;
  const msPerDay = options.msPerDay ?? DAY_MS;
  const nowMs = toMillis(now);

  const terms = [];
  for (const completion of completions) {
    const completedMs = toMillis(completion);
    if (!Number.isFinite(completedMs)) continue;
    const ageDays = (nowMs - completedMs) / msPerDay;
    const boundedAge = Math.max(ageDays, ageFloorDays);
    terms.push(Math.pow(boundedAge, -decay));
  }

  if (terms.length === 0) return -Infinity;
  return Math.log(terms.reduce((sum, term) => sum + term, 0));
}

function glowFromBaseLevel(baseLevel, options = {}) {
  if (!Number.isFinite(baseLevel)) return 0;
  const center = options.glowCenter ?? DEFAULTS.glowCenter;
  const scale = options.glowScale ?? DEFAULTS.glowScale;
  return 1 / (1 + Math.exp(-(baseLevel - center) / scale));
}

function scoreChore(chore, now = Date.now(), options = {}) {
  if (!chore || !Array.isArray(chore.completions)) {
    throw new TypeError('chore.completions must be an array of timestamps');
  }

  const baseLevel = baseLevelActivation(chore.completions, now, options);
  const glow = glowFromBaseLevel(baseLevel, options);
  const threshold = options.attentionThreshold ?? DEFAULTS.attentionThreshold;

  return {
    glow,
    needsAttention: glow < threshold,
    baseLevel,
    completions: chore.completions.length,
  };
}

module.exports = {
  DEFAULTS,
  baseLevelActivation,
  glowFromBaseLevel,
  scoreChore,
};
