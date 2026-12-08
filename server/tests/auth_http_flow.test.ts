import assert from 'node:assert/strict';
import http from 'node:http';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const tempDir = fs.mkdtempSync(path.join(os.tmpdir(), 'career-hub-http-auth-'));
process.env.NODE_ENV = 'test';
process.env.JWT_SECRET = 'phase3-http-secret-with-more-than-16-chars';
process.env.DATABASE_PATH = path.join(tempDir, 'career-hub.sqlite');

const { default: app } = await import('../src/server.js');
const { getDatabase } = await import('../src/db/database.js');
const { aiQueueManager } = await import('../src/services/aiQueue.service.js');
const server = http.createServer(app);
await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', () => resolve()));
const address = server.address();
assert.ok(address && typeof address !== 'string');
const baseUrl = `http://127.0.0.1:${address.port}`;

async function request(pathname: string, options: RequestInit = {}) {
  return fetch(`${baseUrl}${pathname}`, {
    ...options,
    headers: { 'Content-Type': 'application/json', ...(options.headers || {}) }
  });
}

try {
  const email = `http_auth_${Date.now()}@example.test`;
  const password = 'SecurePassword123';
  const signup = await request('/api/auth/signup', {
    method: 'POST',
    body: JSON.stringify({ email, password, fullName: 'HTTP Auth User' })
  });
  assert.equal(signup.status, 201);
  const signupBody = await signup.json() as { token: string; user: { email: string } };
  assert.equal(signupBody.user.email, email);
  assert.ok(signupBody.token);

  const login = await request('/api/v1/auth/login', {
    method: 'POST',
    body: JSON.stringify({ email: email.toUpperCase(), password })
  });
  assert.equal(login.status, 200);
  const loginBody = await login.json() as { token: string };
  assert.ok(loginBody.token);

  const authHeaders = { Authorization: `Bearer ${loginBody.token}` };
  const me = await request('/api/auth/me', { headers: authHeaders });
  assert.equal(me.status, 200);
  const meBody = await me.json() as { user: { email: string } };
  assert.equal(meBody.user.email, email);
  const protectedProfile = await request('/api/profile', { headers: authHeaders });
  assert.equal(protectedProfile.status, 200);

  const logout = await request('/api/v1/auth/logout', { method: 'POST', headers: authHeaders });
  assert.equal(logout.status, 200);

  const revoked = await request('/api/auth/me', { headers: authHeaders });
  assert.equal(revoked.status, 401);
  const revokedBody = await revoked.json() as { error: { code: string } };
  assert.equal(revokedBody.error.code, 'SESSION_REVOKED');
  const revokedProtectedRequest = await request('/api/profile', { headers: authHeaders });
  assert.equal(revokedProtectedRequest.status, 401);
  const revokedProtectedBody = await revokedProtectedRequest.json() as { error: { code: string } };
  assert.equal(revokedProtectedBody.error.code, 'SESSION_REVOKED');

  const database = getDatabase();
  // Account deletion must not report success or erase database records when a
  // resume file cannot be unlinked. A retry should complete after remediation.
  const deletionEmail = `delete_retry_${Date.now()}@example.test`;
  const deletionSignup = await request('/api/auth/signup', {
    method: 'POST',
    body: JSON.stringify({ email: deletionEmail, password, fullName: 'Deletion Retry User' })
  });
  assert.equal(deletionSignup.status, 201);
  const deletionSignupBody = await deletionSignup.json() as { token: string };
  const deletionHeaders = { Authorization: `Bearer ${deletionSignupBody.token}` };
  const deletionUser = database.prepare('SELECT id FROM users WHERE email = ?').get(deletionEmail) as { id: string };
  const uploadDir = fileURLToPath(new URL('../uploads/resumes/', import.meta.url));
  fs.mkdirSync(uploadDir, { recursive: true });
  const blockedPath = path.join(uploadDir, `blocked-${Date.now()}`);
  fs.mkdirSync(blockedPath);
  database.prepare(
    'INSERT INTO resumes (id, user_id, original_filename, stored_filename, file_size, mime_type, file_path) VALUES (?, ?, ?, ?, ?, ?, ?)'
  ).run(`resume_${Date.now()}`, deletionUser.id, 'resume.pdf', 'stored.pdf', 1, 'application/pdf', blockedPath);

  const failedDeletion = await request('/api/user/delete', { method: 'DELETE', headers: deletionHeaders });
  assert.equal(failedDeletion.status, 500);
  assert.ok(database.prepare('SELECT id FROM users WHERE id = ?').get(deletionUser.id));
  assert.ok(database.prepare('SELECT id FROM resumes WHERE user_id = ?').get(deletionUser.id));

  fs.rmSync(blockedPath, { recursive: true, force: true });
  const retryFile = path.join(uploadDir, `retry-${Date.now()}.pdf`);
  fs.writeFileSync(retryFile, 'test resume');
  database.prepare('UPDATE resumes SET file_path = ? WHERE user_id = ?').run(retryFile, deletionUser.id);
  const successfulDeletion = await request('/api/user/delete', { method: 'DELETE', headers: deletionHeaders });
  assert.equal(successfulDeletion.status, 200);
  assert.equal(fs.existsSync(retryFile), false);
  assert.equal(database.prepare('SELECT id FROM users WHERE id = ?').get(deletionUser.id), undefined);

  const tokenVersion = database.prepare('SELECT token_version FROM users WHERE email = ?').get(email) as { token_version: number };
  assert.equal(tokenVersion.token_version, 1);
  database.close();

  console.log('AUTH HTTP FLOW TEST PASSED: signup, login, /me, protected-route access, logout, and revocation verified.');
} finally {
  aiQueueManager.shutdown();
  await new Promise<void>((resolve, reject) => server.close((error) => error ? reject(error) : resolve()));
  fs.rmSync(tempDir, { recursive: true, force: true });
}
