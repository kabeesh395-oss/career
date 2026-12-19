import assert from 'node:assert/strict';
import { createCorsOriginCallback } from '../src/config/cors.js';
import express from 'express';
import { createSecurityHeaders } from '../src/config/security.js';

function isAllowed(
  policy: ReturnType<typeof createCorsOriginCallback>,
  origin: string | undefined
): Promise<boolean> {
  return new Promise(resolve => {
    policy(origin, (error, allowed) => resolve(!error && allowed === true));
  });
}

const productionPolicy = createCorsOriginCallback(
  'https://app.careerhub.ai, https://admin.careerhub.ai',
  'production'
);

assert.equal(await isAllowed(productionPolicy, 'https://app.careerhub.ai'), true);
assert.equal(await isAllowed(productionPolicy, 'https://admin.careerhub.ai'), true);
assert.equal(await isAllowed(productionPolicy, 'https://untrusted.example'), false);
assert.equal(await isAllowed(productionPolicy, undefined), true);

assert.throws(
  () => createCorsOriginCallback('*', 'production'),
  /explicit origins/
);
assert.throws(
  () => createCorsOriginCallback(undefined, 'production'),
  /CORS_ORIGIN/
);
assert.throws(
  () => createCorsOriginCallback('*', 'development'),
  /explicit origins/
);

const developmentPolicy = createCorsOriginCallback(undefined, 'development');
assert.equal(await isAllowed(developmentPolicy, 'http://localhost:5173'), true);
assert.equal(await isAllowed(developmentPolicy, 'https://untrusted.example'), false);

const testPolicy = createCorsOriginCallback(undefined, 'test');
assert.equal(await isAllowed(testPolicy, 'https://any-test-origin.example'), true);

console.log('CORS POLICY TEST PASSED: explicit allowlists, wildcard rejection, production configuration, and test mode verified.');

const securityApp = express();
securityApp.use(createSecurityHeaders());
securityApp.get('/headers', (_req, res) => res.json({ ok: true }));
const securityServer = securityApp.listen(0, '127.0.0.1');
await new Promise<void>((resolve, reject) => {
  securityServer.once('listening', resolve);
  securityServer.once('error', reject);
});
const securityAddress = securityServer.address();
if (!securityAddress || typeof securityAddress === 'string') {
  throw new Error('Could not determine security-header test server port.');
}
try {
  const response = await fetch(`http://127.0.0.1:${securityAddress.port}/headers`);
  const csp = response.headers.get('content-security-policy') || '';
  assert.match(csp, /default-src 'self'/);
  assert.match(csp, /object-src 'none'/);
  assert.match(csp, /frame-ancestors 'none'/);
  assert.match(csp, /script-src 'self'/);
  assert.doesNotMatch(csp, /script-src[^;]*unsafe-inline|script-src[^;]*unsafe-eval/);
  assert.equal(response.headers.get('x-content-type-options'), 'nosniff');
  assert.equal(response.headers.get('x-frame-options'), 'SAMEORIGIN');
} finally {
  await new Promise<void>((resolve, reject) => securityServer.close(error => error ? reject(error) : resolve()));
}

console.log('SECURITY HEADERS TEST PASSED: API CSP, script restrictions, MIME sniffing, and anti-framing verified.');
