import assert from 'node:assert/strict';
import { AptitudeSchema } from '../src/routes/assessment.routes.js';

const validAnswers = { q1: '₹100', q2: '48', q3: 'All analysts are graduates', q4: '50 km/h', q5: 'BJ' };

assert.equal(AptitudeSchema.safeParse({ answers: validAnswers }).success, true, 'all expected question IDs should be accepted');

const { q5: _omitted, ...missingAnswer } = validAnswers;
assert.equal(AptitudeSchema.safeParse({ answers: missingAnswer }).success, false, 'missing expected question ID must be rejected');

assert.equal(AptitudeSchema.safeParse({ answers: { ...validAnswers, q6: 'extra' } }).success, false, 'unknown question ID must be rejected');

assert.equal(
  AptitudeSchema.safeParse({ answers: { a: '1', b: '2', c: '3', d: '4', e: '5' } }).success,
  false,
  'five arbitrary keys must not satisfy the expected question IDs'
);

assert.equal(AptitudeSchema.safeParse({ answers: { ...validAnswers, q1: 100 } }).success, false, 'non-string answers must be rejected');

console.log('ASSESSMENT VALIDATION TEST PASSED: exact IDs, missing IDs, extra IDs, arbitrary keys, and answer types.');
