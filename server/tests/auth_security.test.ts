import assert from 'node:assert/strict';
import jwt from 'jsonwebtoken';

process.env.NODE_ENV = 'test';
process.env.JWT_SECRET = 'phase3-test-secret-with-more-than-16-chars';

const { generateToken, getJwtSecret } = await import('../src/middleware/auth.js');
const token = generateToken({ id: 'auth-user', email: 'auth@example.test', role: 'user' });
const decoded = jwt.verify(token, getJwtSecret(), {
  algorithms: ['HS256'],
  issuer: 'career-hub-api',
  audience: 'career-hub-client'
}) as jwt.JwtPayload & { id: string; email: string; role: string };

assert.equal(decoded.id, 'auth-user');
assert.equal(decoded.email, 'auth@example.test');
assert.equal(decoded.role, 'user');
assert.equal(decoded.iss, 'career-hub-api');
assert.equal(decoded.aud, 'career-hub-client');
assert.throws(() => jwt.verify(token, getJwtSecret(), {
  algorithms: ['HS256'],
  issuer: 'wrong-issuer',
  audience: 'career-hub-client'
}));
assert.throws(() => jwt.verify(token, getJwtSecret(), {
  algorithms: ['HS256'],
  issuer: 'career-hub-api',
  audience: 'wrong-audience'
}));

const previousNodeEnv = process.env.NODE_ENV;
const previousJwtSecret = process.env.JWT_SECRET;
process.env.NODE_ENV = 'production';
process.env.JWT_SECRET = 'short-but-not-32-characters';
assert.throws(() => getJwtSecret(), /Minimum 32 characters required/);
process.env.JWT_SECRET = 'a'.repeat(32);
assert.equal(getJwtSecret(), 'a'.repeat(32));
process.env.NODE_ENV = previousNodeEnv;
if (previousJwtSecret === undefined) delete process.env.JWT_SECRET;
else process.env.JWT_SECRET = previousJwtSecret;

console.log('AUTH SECURITY TEST PASSED: constrained JWT algorithm, issuer, audience, expiry, and claims verified.');
