import assert from 'node:assert/strict';
import http from 'node:http';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import mammoth from 'mammoth';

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
  const edgeStatus = await request('/api/edge-ai/status');
  assert.equal(edgeStatus.status, 200, 'runtime capability status should be publicly readable without exposing user data');
  const edgeStatusBody = await edgeStatus.json() as {
    competitionMetadata?: { edgeAiConcept?: string; supportedWorkloads?: Array<{ name: string; targetNpu: string; format: string; status: string }> }
  };
  const workloads = edgeStatusBody.competitionMetadata?.supportedWorkloads || [];
  assert.ok(workloads.length >= 4, 'runtime capability status should enumerate supported product workflows');
  assert.ok(workloads.every(workload => workload.targetNpu === 'No NPU integration'), 'unimplemented NPU execution must not be presented as active');
  assert.ok(workloads.every(workload => !/active \(local\)|qualcomm ai hub|qnn quantized/i.test(workload.format + ' ' + workload.status)), 'unvalidated hardware workloads must not be claimed');
  assert.match(edgeStatusBody.competitionMetadata?.edgeAiConcept || '', /not implemented or validated/i, 'hardware inference limitation must be explicit');

  const invalidBlankName = await request('/api/auth/signup', {
    method: 'POST',
    body: JSON.stringify({ email: `blank_name_${Date.now()}@example.test`, password: 'SecurePassword123', fullName: '   ' })
  });
  assert.equal(invalidBlankName.status, 422, 'signup must reject names that become empty after trimming');

  const invalidLongName = await request('/api/auth/signup', {
    method: 'POST',
    body: JSON.stringify({ email: `long_name_${Date.now()}@example.test`, password: 'SecurePassword123', fullName: 'A'.repeat(121) })
  });
  assert.equal(invalidLongName.status, 422, 'signup must enforce a bounded display name');

  const email = `http_auth_${Date.now()}@example.test`;
  const password = 'SecurePassword123';
  const signup = await request('/api/auth/signup', {
    method: 'POST',
    body: JSON.stringify({ email, password, fullName: 'HTTP Auth User' })
  });
  assert.equal(signup.status, 201);
  const signupBody = await signup.json() as { token: string; user: { id: string; email: string } };
  assert.equal(signupBody.user.email, email);
  assert.ok(signupBody.token);

  const unknownAccountLogin = await request('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({ email: `missing_${Date.now()}@example.test`, password })
  });
  const wrongPasswordLogin = await request('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({ email, password: 'IncorrectPassword123' })
  });
  assert.equal(unknownAccountLogin.status, 401);
  assert.equal(wrongPasswordLogin.status, 401);
  assert.deepEqual(await unknownAccountLogin.json(), await wrongPasswordLogin.json(), 'unknown accounts and incorrect passwords must have indistinguishable login responses');

  const nativeEmail = `native_cookie_${Date.now()}@example.test`;
  const nativeSignup = await request('/api/auth/signup', {
    method: 'POST',
    headers: { Origin: 'capacitor://localhost', 'X-Client-Platform': 'native' },
    body: JSON.stringify({ email: nativeEmail, password, fullName: 'Native Test User' })
  });
  assert.equal(nativeSignup.status, 201);
  const nativeSignupBody = await nativeSignup.json() as { token?: string };
  assert.ok(nativeSignupBody.token, 'native clients must retain bearer token responses even when a WebView sends Origin');

  const nativeLogin = await request('/api/auth/login', {
    method: 'POST',
    headers: { Origin: 'capacitor://localhost', 'X-Client-Platform': 'native' },
    body: JSON.stringify({ email: nativeEmail, password })
  });
  assert.equal(nativeLogin.status, 200);
  const nativeLoginBody = await nativeLogin.json() as { token?: string };
  assert.ok(nativeLoginBody.token, 'native login must return a bearer token even when WebView sends Origin');
  const nativeMe = await request('/api/auth/me', {
    headers: { Authorization: `Bearer ${nativeLoginBody.token}`, Origin: 'capacitor://localhost', 'X-Client-Platform': 'native' }
  });
  assert.equal(nativeMe.status, 200, 'native login token must restore the authenticated session');

  const browserSignup = await request('/api/auth/signup', {
    method: 'POST',
    headers: { Origin: 'https://career-hub.example' },
    body: JSON.stringify({ email: `browser_cookie_${Date.now()}@example.test`, password, fullName: 'Browser Cookie User' })
  });
  assert.equal(browserSignup.status, 201);
  const browserBody = await browserSignup.json() as { token?: string };
  assert.equal(browserBody.token, undefined);
  const cookieHeader = browserSignup.headers.get('set-cookie') || '';
  const sessionCookie = cookieHeader.match(/cp_session=([^;,]+)/)?.[1];
  const csrfCookie = cookieHeader.match(/cp_csrf=([^;,]+)/)?.[1];
  assert.ok(sessionCookie);
  assert.ok(csrfCookie);
  assert.match(cookieHeader, /cp_session=[^;]+;[^,]*HttpOnly/i);
  const browserCookieHeader = `cp_session=${sessionCookie}; cp_csrf=${csrfCookie}`;
  const browserMe = await request('/api/auth/me', { headers: { Cookie: browserCookieHeader } });
  assert.equal(browserMe.status, 200);
  const csrfRejected = await request('/api/auth/logout', { method: 'POST', headers: { Cookie: browserCookieHeader } });
  assert.equal(csrfRejected.status, 403);
  const browserLogout = await request('/api/auth/logout', {
    method: 'POST',
    headers: { Cookie: browserCookieHeader, 'X-CSRF-Token': decodeURIComponent(csrfCookie!) }
  });
  assert.equal(browserLogout.status, 200);
  assert.match(browserLogout.headers.get('set-cookie') || '', /Max-Age=0/);
  const browserRevoked = await request('/api/auth/me', { headers: { Cookie: browserCookieHeader } });
  assert.equal(browserRevoked.status, 401);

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

  const unsafeProjectUrl = await request('/api/projects', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ title: 'Unsafe Link Project', repository_url: 'javascript:alert(1)' })
  });
  assert.equal(unsafeProjectUrl.status, 422, 'project links must reject executable URL schemes');

  const unsafeLiveUrl = await request('/api/projects', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ title: 'Unsafe Live Link', live_url: 'data:text/html,malicious' })
  });
  assert.equal(unsafeLiveUrl.status, 422, 'live demo links must reject non-HTTP URL schemes');

  const blankProjectTitle = await request('/api/projects', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ title: '   ' })
  });
  assert.equal(blankProjectTitle.status, 422, 'project titles must contain visible non-whitespace text');

  const safeProject = await request('/api/projects', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ title: 'Safe Portfolio Project', repository_url: 'https://github.com/example/safe-project' })
  });
  assert.equal(safeProject.status, 201, 'valid HTTPS project links must remain supported');

  const database = getDatabase();

  const signupProfile = database.prepare('SELECT headline, experience_years, target_role, onboarding_completed FROM profiles WHERE user_id = ?')
    .get(signupBody.user.id) as { headline: string; experience_years: number; target_role: string | null; onboarding_completed: number };
  assert.equal(signupProfile.headline, '', 'signup must not invent a professional headline');
  assert.equal(signupProfile.experience_years, 0, 'signup must not invent professional experience');
  assert.equal(signupProfile.target_role, null, 'signup must not silently choose a target role');
  assert.equal(signupProfile.onboarding_completed, 0);

  // Fresh-graduate zero experience must remain zero, and self-reported skills must not be verified.
  const profileUpdate = await request('/api/profile', {
    method: 'PUT',
    headers: authHeaders,
    body: JSON.stringify({ target_role: 'AI / Machine Learning Engineer', experience_years: 0 })
  });
  assert.equal(profileUpdate.status, 200);
  const profileUpdateBody = await profileUpdate.json() as { profile: { experience_years: number } };
  assert.equal(profileUpdateBody.profile.experience_years, 0);

  database.prepare(
    "INSERT INTO user_skills (id, user_id, skill_id, proficiency_level, verified, source) VALUES (?, ?, ?, ?, 1, 'self_reported')"
  ).run('legacy_unverified_skill', signupBody.user.id, 'skill_ts', 2);

  const unknownSkillAdd = await request('/api/profile/skills', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ skillId: 'unknown-skill', proficiencyLevel: 3 })
  });
  assert.equal(unknownSkillAdd.status, 404);

  const addSkill = await request('/api/profile/skills', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ skillId: 'skill_ts', proficiencyLevel: 3 })
  });
  assert.equal(addSkill.status, 201);
  const addSkillBody = await addSkill.json() as { skills: Array<{ skill_id: string; verified: number; source: string }> };
  const selfReportedSkill = addSkillBody.skills.find(skill => skill.skill_id === 'skill_ts');
  assert.equal(selfReportedSkill?.verified, 0);
  assert.equal(selfReportedSkill?.source, 'self_reported');

  const supportedRolesResponse = await request('/api/career/supported-roles', {
    headers: authHeaders
  });
  assert.equal(supportedRolesResponse.status, 200);
  const supportedRolesBody = await supportedRolesResponse.json() as { roles: string[] };
  assert.ok(supportedRolesBody.roles.includes('AI / Machine Learning Engineer'));

  const onboarding = await request('/api/profile/onboarding', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ targetRole: 'AI / Machine Learning Engineer', experienceYears: 0, selectedSkillIds: ['skill_py'] })
  });
  assert.equal(onboarding.status, 200);
  const onboardingBody = await onboarding.json() as { profile: { experience_years: number }; skills: Array<{ skill_id: string; verified: number; source: string }> };
  assert.equal(onboardingBody.profile.experience_years, 0);
  const onboardingSkill = onboardingBody.skills.find(skill => skill.skill_id === 'skill_py');
  assert.equal(onboardingSkill?.verified, 0);
  assert.equal(onboardingSkill?.source, 'onboarding');

  const unsupportedRoleOnboarding = await request('/api/profile/onboarding', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ targetRole: 'Unmapped Specialist Role', experienceYears: 0, selectedSkillIds: [] })
  });
  assert.equal(unsupportedRoleOnboarding.status, 422, 'onboarding must reject roles without a supported readiness benchmark');

  const invalidOnboarding = await request('/api/profile/onboarding', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ targetRole: 'AI / Machine Learning Engineer', experienceYears: -1, selectedSkillIds: ['unknown-skill'] })
  });
  assert.equal(invalidOnboarding.status, 422);
  const unknownSkillOnboarding = await request('/api/profile/onboarding', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ targetRole: 'AI / Machine Learning Engineer', experienceYears: 0, selectedSkillIds: ['unknown-skill'] })
  });
  assert.equal(unknownSkillOnboarding.status, 422);
  assert.equal(
    (database.prepare('SELECT COUNT(*) as count FROM user_skills WHERE user_id = ? AND skill_id = ?').get(signupBody.user.id, 'unknown-skill') as { count: number }).count,
    0,
    'unknown skills must not be silently accepted'
  );

  // Unsupported roles and missing role selections must never silently fall back
  // to a Full Stack score or roadmap.
  const readinessBeforeUnsupported = (database.prepare(
    'SELECT current_readiness_score FROM profiles WHERE user_id = ?'
  ).get(signupBody.user.id) as { current_readiness_score: number }).current_readiness_score;
  const unsupportedCareer = await request('/api/career/analyze', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ targetRole: 'Unmapped Specialist Role' })
  });
  assert.equal(unsupportedCareer.status, 422);
  const unsupportedCareerBody = await unsupportedCareer.json() as { error: { code: string }; supportedRoles: string[] };
  assert.equal(unsupportedCareerBody.error.code, 'ROLE_BENCHMARK_UNAVAILABLE');
  assert.ok(unsupportedCareerBody.supportedRoles.includes('Full Stack Engineer'));
  assert.equal(
    (database.prepare('SELECT current_readiness_score FROM profiles WHERE user_id = ?').get(signupBody.user.id) as { current_readiness_score: number }).current_readiness_score,
    readinessBeforeUnsupported,
    'unsupported role analysis must not persist a fabricated score'
  );

  const roadmapCountBeforeUnsupported = (database.prepare(
    'SELECT COUNT(*) as count FROM roadmaps WHERE user_id = ?'
  ).get(signupBody.user.id) as { count: number }).count;
  const unsupportedRoadmap = await request('/api/roadmap/generate', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ targetRole: 'Unmapped Specialist Role' })
  });
  assert.equal(unsupportedRoadmap.status, 422);
  assert.equal(
    (database.prepare('SELECT COUNT(*) as count FROM roadmaps WHERE user_id = ?').get(signupBody.user.id) as { count: number }).count,
    roadmapCountBeforeUnsupported,
    'unsupported role must not create a generic roadmap'
  );

  database.prepare('UPDATE profiles SET target_role = ? WHERE user_id = ?').run('', signupBody.user.id);
  const missingRole = await request('/api/career/analyze', { method: 'POST', headers: authHeaders, body: JSON.stringify({}) });
  assert.equal(missingRole.status, 422, 'career analysis must require an explicit saved or requested target role');
  database.prepare('UPDATE profiles SET target_role = ? WHERE user_id = ?').run('AI / Machine Learning Engineer', signupBody.user.id);

  // Assessment endpoints must validate exact server-issued IDs and persist only valid attempts.
  const assessmentQuestionsResponse = await request('/api/assessments/aptitude/questions', { headers: authHeaders });
  assert.equal(assessmentQuestionsResponse.status, 200);
  const assessmentQuestionsBody = await assessmentQuestionsResponse.json() as { questions: Array<Record<string, unknown>> };
  assert.deepEqual(assessmentQuestionsBody.questions.map(question => question.id), ['q1', 'q2', 'q3', 'q4', 'q5']);
  assert.equal(assessmentQuestionsBody.questions.some(question => 'answer' in question), false, 'answer keys must not be exposed');

  const evidenceCountBeforeInvalid = (database.prepare('SELECT COUNT(*) as count FROM career_evidence WHERE user_id = ?').get(signupBody.user.id) as { count: number }).count;
  const invalidAssessment = await request('/api/assessments/aptitude', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ answers: { a: '1', b: '2', c: '3', d: '4', e: '5' } })
  });
  assert.equal(invalidAssessment.status, 422);
  const evidenceCountAfterInvalid = (database.prepare('SELECT COUNT(*) as count FROM career_evidence WHERE user_id = ?').get(signupBody.user.id) as { count: number }).count;
  assert.equal(evidenceCountAfterInvalid, evidenceCountBeforeInvalid, 'invalid assessment must not persist evidence');

  const validAssessment = await request('/api/assessments/aptitude', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ answers: { q1: '₹100', q2: '48', q3: 'All analysts are graduates', q4: '50 km/h', q5: 'BJ' } })
  });
  assert.equal(validAssessment.status, 201);
  const validAssessmentBody = await validAssessment.json() as { score: number; evidence: { correct: number; total: number }; readiness: { pillars: { aptitude: { score: number; evidence: string[] } } } };
  assert.equal(validAssessmentBody.score, 100);
  assert.equal(validAssessmentBody.evidence.correct, 5);
  assert.equal(validAssessmentBody.evidence.total, 5);
  assert.equal(validAssessmentBody.readiness.pillars.aptitude.score, 100);
  assert.equal(validAssessmentBody.readiness.pillars.aptitude.evidence.length, 1);

  const evidenceCountAfterValid = (database.prepare('SELECT COUNT(*) as count FROM career_evidence WHERE user_id = ?').get(signupBody.user.id) as { count: number }).count;
  assert.equal(evidenceCountAfterValid, evidenceCountBeforeInvalid + 1, 'valid assessment should persist exactly one evidence record');


  // Resume analysis must not silently assign a default target role.
  database.prepare('UPDATE profiles SET target_role = NULL WHERE user_id = ?').run(signupBody.user.id);
  const noRoleResumeForm = new FormData();
  noRoleResumeForm.append('resume', new Blob(['A real resume text sample.'], { type: 'text/plain' }), 'resume.txt');
  const noRoleResume = await fetch(`${baseUrl}/api/resume/upload`, {
    method: 'POST',
    headers: authHeaders,
    body: noRoleResumeForm
  });
  assert.equal(noRoleResume.status, 422);
  const noRoleResumeBody = await noRoleResume.json() as { error: { code: string } };
  assert.equal(noRoleResumeBody.error.code, 'TARGET_ROLE_REQUIRED');
  assert.equal(
    (database.prepare('SELECT COUNT(*) as count FROM resumes WHERE user_id = ?').get(signupBody.user.id) as { count: number }).count,
    0,
    'resume upload without a target role must not persist a default-role analysis'
  );
  database.prepare('UPDATE profiles SET target_role = ? WHERE user_id = ?').run('AI / Machine Learning Engineer', signupBody.user.id);

  // Regenerating a roadmap must preserve previous roadmap history and tasks.
  const previousGeminiKey = process.env.GEMINI_API_KEY;
  delete process.env.GEMINI_API_KEY;
  const firstRoadmapResponse = await request('/api/roadmap/generate', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ targetRole: 'Full Stack Engineer' })
  });
  assert.equal(firstRoadmapResponse.status, 201);
  const firstRoadmapBody = await firstRoadmapResponse.json() as { roadmap: { id: string }; items: Array<{ id: string }> };
  assert.ok(firstRoadmapBody.items.length > 0);
  const firstRoadmapItemId = firstRoadmapBody.items[0].id;


  const invalidRoadmapStatus = await request(`/api/roadmap/items/${firstRoadmapItemId}`, {
    method: 'PATCH',
    headers: authHeaders,
    body: JSON.stringify({ status: 'done' })
  });
  assert.equal(invalidRoadmapStatus.status, 422, 'roadmap item status must use the supported state enum');
  assert.equal(
    (database.prepare('SELECT status FROM roadmap_items WHERE id = ? AND user_id = ?').get(firstRoadmapItemId, signupBody.user.id) as { status: string }).status,
    'pending',
    'invalid status must not mutate roadmap persistence'
  );
  const completedRoadmapItem = await request(`/api/roadmap/items/${firstRoadmapItemId}`, {
    method: 'PATCH',
    headers: authHeaders,
    body: JSON.stringify({ status: 'completed' })
  });
  assert.equal(completedRoadmapItem.status, 200, 'valid roadmap completion should persist');
  const completedRoadmapItemBody = await completedRoadmapItem.json() as { item: { status: string }; roadmap: { completed_tasks: number; progress_percent: number } };
  assert.equal(completedRoadmapItemBody.item.status, 'completed');
  assert.equal(completedRoadmapItemBody.roadmap.completed_tasks, 1);
  assert.ok(completedRoadmapItemBody.roadmap.progress_percent > 0);

  const secondRoadmapResponse = await request('/api/roadmap/generate', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ targetRole: 'Full Stack Engineer' })
  });
  assert.equal(secondRoadmapResponse.status, 201);
  const secondRoadmapBody = await secondRoadmapResponse.json() as { roadmap: { id: string }; items: Array<{ id: string }> };
  assert.notEqual(secondRoadmapBody.roadmap.id, firstRoadmapBody.roadmap.id);
  assert.ok(database.prepare('SELECT id FROM roadmaps WHERE id = ? AND user_id = ?').get(firstRoadmapBody.roadmap.id, signupBody.user.id));
  assert.ok(database.prepare('SELECT id FROM roadmap_items WHERE id = ? AND user_id = ?').get(firstRoadmapItemId, signupBody.user.id));
  const roadmapCount = (database.prepare('SELECT COUNT(*) as count FROM roadmaps WHERE user_id = ?').get(signupBody.user.id) as { count: number }).count;
  assert.equal(roadmapCount, 2, 'both generated roadmaps must remain in user history');
  if (previousGeminiKey === undefined) delete process.env.GEMINI_API_KEY;
  else process.env.GEMINI_API_KEY = previousGeminiKey;

  // Dashboard readiness must come from a persisted readiness snapshot, never an activity-derived fallback.
  const dashboardAnalyticsResponse = await request('/api/analytics/dashboard', { headers: authHeaders });
  assert.equal(dashboardAnalyticsResponse.status, 200);
  const dashboardAnalyticsBody = await dashboardAnalyticsResponse.json() as { analytics: { readinessScore: number | null; readinessConfidence: number | null; activityEventCount: number; recentActivity: unknown[] } };
  const persistedReadiness = database.prepare(
    'SELECT overall_score, overall_confidence FROM readiness_snapshots WHERE user_id = ? ORDER BY created_at DESC LIMIT 1'
  ).get(signupBody.user.id) as { overall_score: number; overall_confidence: number } | undefined;
  assert.equal(dashboardAnalyticsBody.analytics.readinessScore, persistedReadiness?.overall_score ?? null);
  assert.equal(dashboardAnalyticsBody.analytics.readinessConfidence, persistedReadiness?.overall_confidence ?? null);
  assert.ok(dashboardAnalyticsBody.analytics.activityEventCount >= dashboardAnalyticsBody.analytics.recentActivity.length);

  // Learning progress must preserve status/percentage invariants and reset timestamps coherently.
  database.prepare(`
    INSERT INTO learning_resources (id, title, provider, url, category, skill_tags, estimated_minutes, difficulty, is_verified)
    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
  `).run('learning_progress_contract', 'Progress Contract Resource', 'Career Hub Test', 'https://example.test/learning', 'Testing', 'TypeScript', 30, 'beginner', 1);

  const invalidCompletedProgress = await request('/api/learning/progress', {
    method: 'POST', headers: authHeaders,
    body: JSON.stringify({ resourceId: 'learning_progress_contract', status: 'completed', progressPercent: 0 })
  });
  assert.equal(invalidCompletedProgress.status, 422, 'completed progress cannot be stored below 100%');
  assert.equal(
    (database.prepare('SELECT COUNT(*) as count FROM learning_progress WHERE user_id = ? AND resource_id = ?').get(signupBody.user.id, 'learning_progress_contract') as { count: number }).count,
    0,
    'invalid learning progress must not be persisted'
  );

  const startedProgress = await request('/api/learning/progress', {
    method: 'POST', headers: authHeaders,
    body: JSON.stringify({ resourceId: 'learning_progress_contract', status: 'started', progressPercent: 35 })
  });
  assert.equal(startedProgress.status, 200);
  const startedProgressBody = await startedProgress.json() as { resource: { user_status: string; user_progress: number; started_at: string | null; completed_at: string | null } };
  assert.equal(startedProgressBody.resource.user_status, 'started');
  assert.equal(startedProgressBody.resource.user_progress, 35);
  assert.ok(startedProgressBody.resource.started_at);
  assert.equal(startedProgressBody.resource.completed_at, null);

  const completedProgress = await request('/api/learning/progress', {
    method: 'POST', headers: authHeaders,
    body: JSON.stringify({ resourceId: 'learning_progress_contract', status: 'completed' })
  });
  assert.equal(completedProgress.status, 200);
  const completedProgressBody = await completedProgress.json() as { resource: { user_status: string; user_progress: number; started_at: string | null; completed_at: string | null } };
  assert.equal(completedProgressBody.resource.user_status, 'completed');
  assert.equal(completedProgressBody.resource.user_progress, 100);
  assert.ok(completedProgressBody.resource.started_at);
  assert.ok(completedProgressBody.resource.completed_at);

  const resetProgress = await request('/api/learning/progress', {
    method: 'POST', headers: authHeaders,
    body: JSON.stringify({ resourceId: 'learning_progress_contract', status: 'not_started' })
  });
  assert.equal(resetProgress.status, 200);
  const resetProgressBody = await resetProgress.json() as { resource: { user_status: string; user_progress: number; started_at: string | null; completed_at: string | null } };
  assert.equal(resetProgressBody.resource.user_status, 'not_started');
  assert.equal(resetProgressBody.resource.user_progress, 0);
  assert.equal(resetProgressBody.resource.started_at, null);
  assert.equal(resetProgressBody.resource.completed_at, null);

  const learningResources = await request('/api/learning/resources', { headers: authHeaders });
  assert.equal(learningResources.status, 200);
  const learningResourcesBody = await learningResources.json() as { resources: Array<{ id: string; user_status: string; user_progress: number }> };
  const resetResource = learningResourcesBody.resources.find(resource => resource.id === 'learning_progress_contract');
  assert.equal(resetResource?.user_status, 'not_started');
  assert.equal(resetResource?.user_progress, 0);


  const invalidSprint = await request('/api/learning/sprints', {
    method: 'POST', headers: authHeaders,
    body: JSON.stringify({ title: 'Bad dates', goal: '', startDate: '2026-12-24', endDate: '2026-12-10', targetHours: 8, resourceIds: ['learning_progress_contract'] })
  });
  assert.equal(invalidSprint.status, 422);

  const createdSprint = await request('/api/learning/sprints', {
    method: 'POST', headers: authHeaders,
    body: JSON.stringify({ title: 'Two-week TypeScript sprint', goal: 'Build a typed API.', startDate: '2026-12-10', endDate: '2026-12-24', targetHours: 8, resourceIds: ['learning_progress_contract'] })
  });
  assert.equal(createdSprint.status, 201);
  const createdSprintBody = await createdSprint.json() as { sprint: { id: string; progress_percent: number; resource_count: number } };
  const sprintId = createdSprintBody.sprint.id;
  assert.equal(createdSprintBody.sprint.progress_percent, 0);
  assert.equal(createdSprintBody.sprint.resource_count, 1);

  const updateSprint = await request(`/api/learning/sprints/${sprintId}`, {
    method: 'PUT', headers: authHeaders,
    body: JSON.stringify({ title: 'Updated TypeScript sprint', goal: 'Finish the API.', startDate: '2026-12-10', endDate: '2026-12-26', targetHours: 10, resourceIds: ['learning_progress_contract'] })
  });
  assert.equal(updateSprint.status, 200);

  await request('/api/learning/progress', {
    method: 'POST', headers: authHeaders,
    body: JSON.stringify({ resourceId: 'learning_progress_contract', status: 'started', progressPercent: 50 })
  });
  const startedSprintList = await request('/api/learning/sprints', { headers: authHeaders });
  const startedSprintListBody = await startedSprintList.json() as { sprints: Array<{ id: string; progress_percent: number }> };
  assert.equal(startedSprintListBody.sprints.find(item => item.id === sprintId)?.progress_percent, 50);

  await request('/api/learning/progress', {
    method: 'POST', headers: authHeaders,
    body: JSON.stringify({ resourceId: 'learning_progress_contract', status: 'completed' })
  });
  const sprintList = await request('/api/learning/sprints', { headers: authHeaders });
  const sprintListBody = await sprintList.json() as { sprints: Array<{ id: string; progress_percent: number; status: string }> };
  assert.equal(sprintListBody.sprints.find(item => item.id === sprintId)?.progress_percent, 100);
  assert.equal(sprintListBody.sprints.find(item => item.id === sprintId)?.status, 'completed');

  const deleteSprint = await request(`/api/learning/sprints/${sprintId}`, { method: 'DELETE', headers: authHeaders });
  assert.equal(deleteSprint.status, 200);
  const emptySprintList = await request('/api/learning/sprints', { headers: authHeaders });
  assert.equal(((await emptySprintList.json()) as { sprints: unknown[] }).sprints.length, 0);

  database.prepare(`
    INSERT INTO resumes (
      id, user_id, original_filename, stored_filename, file_size, mime_type,
      file_path, extracted_text, status, created_at, updated_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'analyzed', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
  `).run(
    'resume_privacy_test',
    signupBody.user.id,
    'candidate-resume.pdf',
    'internal-storage-name.pdf',
    2048,
    'application/pdf',
    '/srv/career/uploads/resumes/internal-storage-name.pdf',
    'Private extracted resume text'
  );

  const ownResumeMatch = await request('/api/resume/analyze-jd', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ jobDescription: 'Seeking TypeScript and PostgreSQL experience.', resumeId: 'resume_privacy_test' })
  });
  assert.equal(ownResumeMatch.status, 200);
  const ownResumeMatchBody = await ownResumeMatch.json() as { candidateResumeUsed: boolean; resumeId: string };
  assert.equal(ownResumeMatchBody.candidateResumeUsed, true);
  assert.equal(ownResumeMatchBody.resumeId, 'resume_privacy_test');

  const oversizedJobDescription = await request('/api/resume/analyze-jd', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ jobDescription: 'x'.repeat(30001) })
  });
  assert.equal(oversizedJobDescription.status, 422);

  const resumeListResponse = await request('/api/resume', { headers: authHeaders });
  assert.equal(resumeListResponse.status, 200);
  const resumeListBody = await resumeListResponse.json() as { resumes: Array<Record<string, unknown>> };
  assert.equal(resumeListBody.resumes.length, 1);
  assert.equal(resumeListBody.resumes[0].original_filename, 'candidate-resume.pdf');
  assert.equal(resumeListBody.resumes[0].file_size, 2048);
  assert.equal('file_path' in resumeListBody.resumes[0], false);
  assert.equal('stored_filename' in resumeListBody.resumes[0], false);
  assert.equal('extracted_text' in resumeListBody.resumes[0], false);

  database.prepare(`
    INSERT INTO projects (id, user_id, title, description, repository_url, status, technologies)
    VALUES (?, ?, ?, ?, ?, ?, ?)
  `).run('resume-builder-owned-project', signupBody.user.id, 'Owned Test Project', 'A project entered by this account.', 'https://github.com/example/owned-project', 'completed', 'TypeScript');
  database.prepare(`
    INSERT INTO projects (id, user_id, title, description, repository_url, status, technologies)
    VALUES (?, ?, ?, ?, ?, ?, ?)
  `).run('resume-builder-sample-project', signupBody.user.id, 'Legacy Sample Project', 'Legacy sample content.', 'https://github.com/alexchen/sample-project', 'completed', 'Python');

  const profileResume = await request('/api/resume/builder', { headers: authHeaders });
  assert.equal(profileResume.status, 200);
  const profileResumeBody = await profileResume.json() as { resumeText: string; source: string };
  assert.equal(profileResumeBody.source, 'saved_profile_skills_projects_work_experience');
  assert.ok(profileResumeBody.resumeText.includes(signupBody.user.email));
  assert.ok(profileResumeBody.resumeText.includes('Owned Test Project'));
  assert.ok(!profileResumeBody.resumeText.includes('TARGET ROLE: Full Stack Engineer'), 'default target-role placeholders must not be presented as user-selected resume content');
  assert.ok(!profileResumeBody.resumeText.includes('Legacy Sample Project'));
  assert.ok(profileResumeBody.resumeText.includes('Employer names, job titles, dates and achievements are not stored'));

  const invalidWorkExperience = await request('/api/profile/work-experience', {
    method: 'POST', headers: authHeaders,
    body: JSON.stringify({ companyName: 'Example Labs', jobTitle: 'Intern', startDate: '2023-06', endDate: '2022-05', isCurrent: false })
  });
  assert.equal(invalidWorkExperience.status, 422, 'work history must reject an end date before its start date');

  const workExperienceResponse = await request('/api/profile/work-experience', {
    method: 'POST', headers: authHeaders,
    body: JSON.stringify({
      companyName: 'Example Labs', jobTitle: 'Software Intern', employmentType: 'internship',
      location: 'Coimbatore, India', startDate: '2024-01', endDate: '2024-06',
      isCurrent: false, description: 'Built a TypeScript API and added regression tests.'
    })
  });
  assert.equal(workExperienceResponse.status, 201);
  const workExperienceBody = await workExperienceResponse.json() as { workExperience: { id: string; company_name: string; job_title: string } };
  assert.equal(workExperienceBody.workExperience.company_name, 'Example Labs');
  const workExperienceId = workExperienceBody.workExperience.id;

  const profileWithWork = await request('/api/profile', { headers: authHeaders });
  assert.equal(profileWithWork.status, 200);
  const profileWithWorkBody = await profileWithWork.json() as { workExperience: Array<{ id: string }> };
  assert.ok(profileWithWorkBody.workExperience.some(entry => entry.id === workExperienceId));

  const builderWithWork = await request('/api/resume/builder', { headers: authHeaders });
  const builderWithWorkBody = await builderWithWork.json() as { resumeText: string };
  assert.ok(builderWithWorkBody.resumeText.includes('Software Intern — Example Labs'));
  assert.ok(builderWithWorkBody.resumeText.includes('2024-01 – 2024-06'));
  assert.ok(builderWithWorkBody.resumeText.includes('Built a TypeScript API and added regression tests.'));

  const profileResumeDocx = await request('/api/resume/builder/export?format=docx', { headers: authHeaders });
  assert.equal(profileResumeDocx.status, 200);
  const profileDocx = await mammoth.extractRawText({ buffer: Buffer.from(await profileResumeDocx.arrayBuffer()) });
  assert.ok(profileDocx.value.includes('Owned Test Project'));
  assert.ok(!profileDocx.value.includes('Legacy Sample Project'));

  const profileResumeContent = await request('/api/resume/builder/content', { headers: authHeaders });
  assert.equal(profileResumeContent.status, 200);
  const profileResumeContentBody = await profileResumeContent.json() as { filename: string; text: string };
  assert.equal(profileResumeContentBody.text, builderWithWorkBody.resumeText);
  assert.match(profileResumeContent.headers.get('cache-control') || '', /no-store/);

  const { createResumeDocx } = await import('../src/services/resumeExport.service.js');
  const xmlSafeDocx = createResumeDocx('Valid text\u0000with control\u000B and emoji 😀');
  const xmlSafeText = await mammoth.extractRawText({ buffer: xmlSafeDocx });
  assert.equal(xmlSafeText.value.trimEnd(), 'Valid textwith control and emoji 😀', 'DOCX export must strip invalid XML controls while preserving Unicode');

  const docxExport = await request('/api/resume/resume_privacy_test/export?format=docx', { headers: authHeaders });
  assert.equal(docxExport.status, 200);
  assert.ok((docxExport.headers.get('content-type') || '').includes('application/vnd.openxmlformats-officedocument.wordprocessingml.document'));
  assert.ok((docxExport.headers.get('content-disposition') || '').includes('candidate-resume.docx'));
  const docxBuffer = Buffer.from(await docxExport.arrayBuffer());
  const docxText = await mammoth.extractRawText({ buffer: docxBuffer });
  assert.equal(docxText.value.trim(), 'Private extracted resume text', 'DOCX export must contain only the stored owner resume text');

  const resumeContent = await request('/api/resume/resume_privacy_test/content', { headers: authHeaders });
  assert.equal(resumeContent.status, 200);
  const resumeContentBody = await resumeContent.json() as { filename: string; text: string };
  assert.equal(resumeContentBody.filename, 'candidate-resume.pdf');
  assert.equal(resumeContentBody.text, 'Private extracted resume text');
  assert.match(resumeContent.headers.get('cache-control') || '', /no-store/);

  const otherUserToken = (await request('/api/auth/signup', {
    method: 'POST',
    body: JSON.stringify({ email: `other_resume_${Date.now()}@example.test`, password, fullName: 'Other User' })
  }).then(response => response.json()) as { token: string }).token;
  const foreignResumeMatch = await request('/api/resume/analyze-jd', {
    method: 'POST',
    headers: { Authorization: `Bearer ${otherUserToken}` },
    body: JSON.stringify({ jobDescription: 'Seeking TypeScript experience.', resumeId: 'resume_privacy_test' })
  });
  assert.equal(foreignResumeMatch.status, 404);

  const foreignWorkUpdate = await request(`/api/profile/work-experience/${workExperienceId}`, {
    method: 'PUT',
    headers: { Authorization: `Bearer ${otherUserToken}` },
    body: JSON.stringify({ companyName: 'Other', jobTitle: 'Other', startDate: '2024-01', endDate: '2024-02', isCurrent: false })
  });
  assert.equal(foreignWorkUpdate.status, 404, 'users cannot update another account work history');

  const updatedWorkExperience = await request(`/api/profile/work-experience/${workExperienceId}`, {
    method: 'PUT', headers: authHeaders,
    body: JSON.stringify({
      companyName: 'Example Labs', jobTitle: 'Junior Software Intern', employmentType: 'internship',
      location: 'Coimbatore, India', startDate: '2024-01', endDate: '2024-06',
      isCurrent: false, description: 'Updated user-entered role details.'
    })
  });
  assert.equal(updatedWorkExperience.status, 200);

  const deletedWorkExperience = await request(`/api/profile/work-experience/${workExperienceId}`, {
    method: 'DELETE', headers: authHeaders
  });
  assert.equal(deletedWorkExperience.status, 200);
  const deletedWorkBuilder = await request('/api/resume/builder', { headers: authHeaders });
  const deletedWorkBuilderBody = await deletedWorkBuilder.json() as { resumeText: string };
  assert.ok(!deletedWorkBuilderBody.resumeText.includes('Junior Software Intern — Example Labs'));

  const otherProfileResume = await request('/api/resume/builder', {
    headers: { Authorization: `Bearer ${otherUserToken}` }
  });
  assert.equal(otherProfileResume.status, 200);
  const otherProfileResumeBody = await otherProfileResume.json() as { resumeText: string };
  assert.ok(!otherProfileResumeBody.resumeText.includes('Owned Test Project'), 'profile resume builder must be scoped to the authenticated account');

  const forbiddenResumeExport = await request('/api/resume/resume_privacy_test/export?format=docx', {
    headers: { Authorization: `Bearer ${otherUserToken}` }
  });
  assert.equal(forbiddenResumeExport.status, 404, 'resume export must not disclose another user\'s stored content');

  const deletionEmail = `delete_reauth_${Date.now()}@example.test`;
  const deletionSignup = await request('/api/auth/signup', {
    method: 'POST',
    body: JSON.stringify({ email: deletionEmail, password, fullName: 'Deletion Reauth User' })
  });
  assert.equal(deletionSignup.status, 201);
  const deletionSignupBody = await deletionSignup.json() as { token: string; user: { id: string } };
  const deletionUserId = deletionSignupBody.user.id;
  const deletionHeaders = { Authorization: `Bearer ${deletionSignupBody.token}` };
  const deletionWorkId = `work_delete_${Date.now()}`;
  database.prepare('INSERT INTO work_experiences (id, user_id, company_name, job_title, start_date) VALUES (?, ?, ?, ?, ?)').run(
    deletionWorkId, deletionUserId, 'Private Company', 'Private Role', '2024-01'
  );

  const deletionWithoutPassword = await request('/api/user/delete', {
    method: 'DELETE', headers: deletionHeaders, body: JSON.stringify({})
  });
  assert.equal(deletionWithoutPassword.status, 422, 'account deletion must require current-password reauthentication');
  const deletionWithWrongPassword = await request('/api/user/delete', {
    method: 'DELETE', headers: deletionHeaders, body: JSON.stringify({ password: 'WrongPassword123' })
  });
  assert.equal(deletionWithWrongPassword.status, 401);
  assert.ok(database.prepare('SELECT id FROM users WHERE id = ?').get(deletionUserId), 'failed reauthentication must preserve the account');
  const deletionWithCorrectPassword = await request('/api/user/delete', {
    method: 'DELETE', headers: deletionHeaders, body: JSON.stringify({ password })
  });
  assert.equal(deletionWithCorrectPassword.status, 200);
  assert.equal(database.prepare('SELECT id FROM users WHERE id = ?').get(deletionUserId), undefined);
  assert.equal(database.prepare('SELECT id FROM work_experiences WHERE id = ?').get(deletionWorkId), undefined, 'account deletion must cascade to work history');

  // A failed filesystem cleanup must preserve account rows and allow a safe retry.
  const retryEmail = `delete_retry_${Date.now()}@example.test`;
  const retrySignup = await request('/api/auth/signup', {
    method: 'POST',
    body: JSON.stringify({ email: retryEmail, password, fullName: 'Deletion Retry User' })
  });
  assert.equal(retrySignup.status, 201);
  const retrySignupBody = await retrySignup.json() as { token: string; user: { id: string } };
  const retryUserId = retrySignupBody.user.id;
  const retryHeaders = { Authorization: `Bearer ${retrySignupBody.token}` };
  const uploadDir = fileURLToPath(new URL('../uploads/resumes/', import.meta.url));
  fs.mkdirSync(uploadDir, { recursive: true });
  const blockedPath = path.join(uploadDir, `blocked-${Date.now()}`);
  fs.mkdirSync(blockedPath);
  database.prepare(
    'INSERT INTO resumes (id, user_id, original_filename, stored_filename, file_size, mime_type, file_path) VALUES (?, ?, ?, ?, ?, ?, ?)'
  ).run(`resume_${Date.now()}`, retryUserId, 'resume.pdf', 'stored.pdf', 1, 'application/pdf', blockedPath);

  const failedCleanup = await request('/api/user/delete', {
    method: 'DELETE', headers: retryHeaders, body: JSON.stringify({ password })
  });
  assert.equal(failedCleanup.status, 500);
  assert.ok(database.prepare('SELECT id FROM users WHERE id = ?').get(retryUserId));
  assert.ok(database.prepare('SELECT id FROM resumes WHERE user_id = ?').get(retryUserId));

  fs.rmSync(blockedPath, { recursive: true, force: true });
  const retryFile = path.join(uploadDir, `retry-${Date.now()}.pdf`);
  fs.writeFileSync(retryFile, 'test resume');
  database.prepare('UPDATE resumes SET file_path = ? WHERE user_id = ?').run(retryFile, retryUserId);
  const successfulRetry = await request('/api/user/delete', {
    method: 'DELETE', headers: retryHeaders, body: JSON.stringify({ password })
  });
  assert.equal(successfulRetry.status, 200);
  assert.equal(fs.existsSync(retryFile), false);
  assert.equal(database.prepare('SELECT id FROM users WHERE id = ?').get(retryUserId), undefined);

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

  const tokenVersion = database.prepare('SELECT token_version FROM users WHERE email = ?').get(email) as { token_version: number };
  assert.equal(tokenVersion.token_version, 1);
  database.close();

  console.log('AUTH HTTP FLOW TEST PASSED: signup, login, /me, protected-route access, logout, and revocation verified.');
} finally {
  aiQueueManager.shutdown();
  await new Promise<void>((resolve, reject) => server.close((error) => error ? reject(error) : resolve()));
  fs.rmSync(tempDir, { recursive: true, force: true });
}
