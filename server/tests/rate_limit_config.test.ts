import assert from 'node:assert/strict';
import { readPositiveLimit } from '../src/middleware/rateLimit.js';

assert.equal(readPositiveLimit(undefined, 100), 100);
assert.equal(readPositiveLimit('', 100), 100);
assert.equal(readPositiveLimit('250', 100), 250);
assert.equal(readPositiveLimit(' 12 ', 100), 12);
assert.equal(readPositiveLimit('0', 100), 100);
assert.equal(readPositiveLimit('-1', 100), 100);
assert.equal(readPositiveLimit('2.5', 100), 100);
assert.equal(readPositiveLimit('10requests', 100), 100);
assert.equal(readPositiveLimit('100001', 100), 100);
assert.equal(readPositiveLimit('invalid', 10), 10);

console.log('RATE LIMIT CONFIG TEST PASSED: only bounded positive integers override safe defaults.');
