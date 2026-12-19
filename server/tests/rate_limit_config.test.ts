import assert from 'node:assert/strict';

process.env.RATE_LIMIT_MAX = '250';
process.env.AI_RATE_LIMIT_MAX = '5';
process.env.AUTH_RATE_LIMIT_MAX = '15';

const { readPositiveLimit, rateLimitSettings } = await import('../src/middleware/rateLimit.js');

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
assert.deepEqual(rateLimitSettings, { api: 250, ai: 5, authentication: 15 });

console.log('RATE LIMIT CONFIG TEST PASSED: dotenv-backed limits are loaded and bounded positive integers override safe defaults.');
