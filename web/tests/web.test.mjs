import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { normalizeText, matchesExpression, evaluateSampleText } from '../src/rules-engine.js';

const rulesPath = path.resolve(import.meta.dirname, '..', '..', 'config', 'recognition_rules.json');
const rulesConfig = JSON.parse(fs.readFileSync(rulesPath, 'utf-8'));

test('normalizeText unifies accents, apostrophes, and arrows', () => {
  assert.equal(normalizeText('  S’abonner  '), "s'abonner");
  assert.equal(normalizeText('Abonné ⌄'), 'abonne');
  assert.equal(normalizeText('Tâche suivante →'), 'tache suivante');
});

test('distinguishes follow vs following and s abonner vs abonne', () => {
  assert.equal(matchesExpression(normalizeText('Follow'), 'follow'), true);
  assert.equal(matchesExpression(normalizeText('Following'), 'follow'), false);
  assert.equal(matchesExpression(normalizeText('Suivre'), 'suivre'), true);
  assert.equal(matchesExpression(normalizeText('Suivi(e)'), 'suivre'), false);
  assert.equal(matchesExpression(normalizeText('Abonné ⌄'), "s'abonner"), false);
});

test('evaluates real screenshot labels via recognition_rules.json', () => {
  const notSub = evaluateSampleText('S’abonner', rulesConfig);
  assert.equal(notSub.ruleName, 'PROFILE_NOT_SUBSCRIBED');

  const alreadySub = evaluateSampleText('Abonné ⌄', rulesConfig);
  assert.equal(alreadySub.ruleName, 'PROFILE_ALREADY_SUBSCRIBED');

  const countdown = evaluateSampleText('Commencer dans 2s', rulesConfig);
  assert.equal(countdown.ruleName, 'TASK_COUNTDOWN_WAIT');

  const taken = evaluateSampleText('Toutes les places sont prises', rulesConfig);
  assert.equal(taken.ruleName, 'TASK_UNAVAILABLE_TAKEN');
});
