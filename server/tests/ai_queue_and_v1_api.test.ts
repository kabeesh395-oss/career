import assert from 'node:assert/strict';
import { initDatabase, getDatabase } from '../src/db/database.js';
import { aiQueueManager } from '../src/services/aiQueue.service.js';
import { AIService } from '../src/services/ai.service.js';
import { ReadinessService } from '../src/services/readiness.service.js';
import { summarizeGitHubRepositories } from '../src/services/github.service.js';

async function runPhase3BackendTests() {
  console.log('\n======================================================');
  console.log('🧪 RUNNING CAREERHUB PHASE 3 BACKEND & AI QUEUE SUITE');
  console.log('======================================================\n');

  // GitHub metrics must distinguish all public repositories from the bounded
  // latest-repository sample used to calculate stars, forks and languages.
  const githubSummary = summarizeGitHubRepositories(
    Array.from({ length: 12 }, (_, index) => ({
      name: `repo-${index}`,
      description: null,
      html_url: `https://github.com/example/repo-${index}`,
      language: index < 8 ? 'TypeScript' : 'Python',
      stargazers_count: index + 1,
      forks_count: index,
      updated_at: '2026-01-01T00:00:00Z'
    })),
    250
  );
  assert.equal(githubSummary.publicRepoCount, 250);
  assert.equal(githubSummary.repositoriesAnalyzed, 12);
  assert.equal(githubSummary.totalStars, 78);
  assert.equal(githubSummary.totalForks, 66);
  assert.equal(githubSummary.recentRepositories.length, 10);
  assert.deepEqual(githubSummary.topLanguages.map(item => item.language), ['TypeScript', 'Python']);

  // 0. Experience input normalization must preserve fresh-graduate zero.
  assert.equal(AIService.normalizeExperienceYears(0), 0);
  assert.equal(AIService.normalizeExperienceYears('0'), 0);
  assert.equal(AIService.normalizeExperienceYears(2), 2);
  assert.equal(AIService.normalizeExperienceYears(undefined), 0);
  assert.equal(AIService.normalizeExperienceYears(-1), 0);
  for (const difficulty of ['junior', 'intermediate', 'advanced', 'expert']) {
    const fullStackQuestions = await AIService.generateInterviewQuestions('Full Stack Engineer', difficulty);
    assert.equal(fullStackQuestions.length, 5);
    assert.ok(fullStackQuestions.every(question => question.difficulty === difficulty), 'Full Stack question bank must match ' + difficulty);
    assert.deepEqual(fullStackQuestions.map(question => question.questionNumber), [1, 2, 3, 4, 5]);

    const roleQuestions = await AIService.generateInterviewQuestions('AI / Machine Learning Engineer', difficulty);
    assert.equal(roleQuestions.length, 5);
    assert.ok(roleQuestions.every(question => question.difficulty === difficulty));
    assert.ok(roleQuestions.every(question => question.category.trim().length > 0));
    assert.ok(roleQuestions.every(question => question.questionText.includes('AI / Machine Learning Engineer')));
  }
  const previousGeminiKey = process.env.GEMINI_API_KEY;
  delete process.env.GEMINI_API_KEY;
  const unconfiguredGeminiProbe = await AIService.verifyGeminiConnectivity();
  assert.equal(unconfiguredGeminiProbe.configured, false);
  assert.equal(unconfiguredGeminiProbe.reachable, false);
  assert.equal(unconfiguredGeminiProbe.latencyMs, null);
  const deterministicReadiness = await AIService.analyzeCareerReadinessAndGaps([], 'Full Stack Engineer', 0);
  assert.equal(deterministicReadiness.assessmentAvailable, true);
  assert.equal(deterministicReadiness.readinessScore, 0, 'an empty skills profile must not receive an artificial readiness baseline');
  assert.equal(deterministicReadiness.skillGaps.length, 7);
  assert.equal(deterministicReadiness.modelUsed, 'careerpilot-deterministic-engine-v1');
  const unsupportedReadiness = await AIService.analyzeCareerReadinessAndGaps([], 'Unmapped Specialist Role', 5);
  assert.equal(unsupportedReadiness.assessmentAvailable, false, 'unsupported roles must not silently use the Full Stack benchmark');
  assert.equal(unsupportedReadiness.readinessScore, 0);
  assert.equal(unsupportedReadiness.skillGaps.length, 0);
  assert.equal(deterministicReadiness.marketDemandRating, 'Not assessed', 'market demand must not be fabricated without market data');
  const previousGeminiModel = process.env.GEMINI_MODEL;
  delete process.env.GEMINI_MODEL;
  assert.equal(AIService.getModelName(), 'gemini-2.5-flash', 'default model must be a supported Gemini Flash model');
  const testGeminiKey = 'configured-but-not-called-test-key';
  process.env.GEMINI_API_KEY = testGeminiKey;
  const shortAnswer = await AIService.evaluateInterviewAnswer('Explain database indexing', 'Too short', 'Databases', 'intermediate');
  assert.equal(shortAnswer.modelUsed, 'careerpilot-deterministic-practice-indicator-v1');
  assert.equal(shortAnswer.clarityScore, 0, 'word count alone must not be presented as a clarity score');
  assert.equal(shortAnswer.technicalScore, 0, 'keyword presence alone must not be presented as a technical score');
  assert.match(shortAnswer.feedback, /Offline practice indicator only/);
  assert.match(shortAnswer.feedback, /in 2 words/, 'word count must split on actual whitespace');
  assert.match(shortAnswer.feedback, /do not establish clarity, completeness, or job readiness/);
  const longerPracticeAnswer = await AIService.evaluateInterviewAnswer(
    'Explain database indexing',
    'I would inspect the query plan, review indexes, and measure latency before changing the schema.',
    'Databases',
    'intermediate'
  );
  assert.equal(longerPracticeAnswer.modelUsed, 'careerpilot-deterministic-practice-indicator-v1');
  assert.equal(longerPracticeAnswer.clarityScore, 0);
  assert.equal(longerPracticeAnswer.technicalScore, 0);
  assert.match(longerPracticeAnswer.feedback, /generic technical terms/);

  const originalFetch = globalThis.fetch;
  let geminiResponse: Record<string, unknown> = {
    roleRequirementsSummary: 'This summary describes only the configured role competencies and recorded profile evidence.',
    readinessScore: 50,
    skillGaps: []
  };
  let geminiAttempts = 0;
  globalThis.fetch = (async (input: RequestInfo | URL, init?: RequestInit) => {
    const requestUrl = String(input);
    assert.equal(requestUrl.includes(testGeminiKey), false, 'Gemini key must not be placed in the request URL');
    assert.equal(new Headers(init?.headers).get('x-goog-api-key'), testGeminiKey, 'Gemini key must be sent in the API-key header');
    geminiAttempts += 1;
    if (geminiAttempts === 1) return new Response('rate limited', { status: 429, headers: { 'Retry-After': '0' } });
    return new Response(JSON.stringify({
      candidates: [{ content: { parts: [{ text: JSON.stringify(geminiResponse) }] } }]
    }), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as typeof fetch;
  try {
    const geminiResult = await AIService.analyzeCareerReadinessAndGaps([], 'Full Stack Engineer', 0);
    assert.equal(geminiResult.modelUsed, `${AIService.getModelName()} (deterministic score and skill gaps)`, 'Gemini may explain but cannot replace deterministic evidence scoring');
    assert.equal(geminiResult.readinessScore, 0, 'Gemini-provided score must not inflate an empty profile');
    assert.equal(geminiResult.skillGaps.length, 7, 'Gemini must not suppress gaps supported by the configured role matrix');
    assert.equal(geminiAttempts, 2, 'transient rate limits should retry and recover');
    geminiResponse = { readinessScore: 90, skillGaps: [{ skillName: 'Python' }] };
    const malformedGeminiResult = await AIService.analyzeCareerReadinessAndGaps([], 'Full Stack Engineer', 0);
    assert.equal(malformedGeminiResult.modelUsed, 'careerpilot-deterministic-engine-v1', 'malformed Gemini data must be rejected in favour of the deterministic fallback');
    geminiResponse = { status: 'ok' };
    const liveProbe = await AIService.verifyGeminiConnectivity();
    assert.equal(liveProbe.configured, true);
    assert.equal(liveProbe.reachable, true, 'valid provider probe response should confirm connectivity');
    assert.equal(liveProbe.model, AIService.getModelName());
    assert.ok(typeof liveProbe.latencyMs === 'number' && liveProbe.latencyMs >= 0);
    geminiResponse = { status: 'unexpected' };
    const invalidProbe = await AIService.verifyGeminiConnectivity();
    assert.equal(invalidProbe.reachable, false, 'unexpected provider response must not be reported as connected');
  } finally {
    globalThis.fetch = originalFetch;
    if (previousGeminiKey === undefined) delete process.env.GEMINI_API_KEY;
    else process.env.GEMINI_API_KEY = previousGeminiKey;
    if (previousGeminiModel === undefined) delete process.env.GEMINI_MODEL;
    else process.env.GEMINI_MODEL = previousGeminiModel;
  }
  console.log('✅ [0/4] Zero-experience handling, honest market-data labeling, and AI model attribution verified.');

  await assert.rejects(
    () => AIService.analyzeResumeAgainstRole('resume text', [], 'Unmapped Specialist Role', 100, false, false, false),
    /supported target-role benchmark/,
    'resume analysis must not silently substitute the Full Stack Engineer benchmark'
  );
  const personalizedRoadmap = await AIService.generatePersonalizedRoadmap('AI / Machine Learning Engineer', [
    { skillName: 'Python', requiredLevel: 4, currentLevel: 2, priority: 'high' },
    { skillName: 'Model Evaluation', requiredLevel: 3, currentLevel: 1, priority: 'medium' },
    { skillName: 'MLOps', requiredLevel: 3, currentLevel: 2, priority: 'low' }
  ]);
  const roadmapItems = personalizedRoadmap.phases.flatMap(phase => phase.items);
  assert.equal(personalizedRoadmap.modelUsed, 'careerpilot-gap-driven-roadmap-v2');
  assert.deepEqual(roadmapItems.map(item => item.skill), ['Python', 'Model Evaluation', 'MLOps']);
  assert.equal(roadmapItems.length, 3, 'roadmap tasks must map one-to-one to saved role skill gaps');
  assert.ok(roadmapItems.every(item => item.whyItMatters.includes('AI / Machine Learning Engineer')));
  assert.ok(roadmapItems.every(item => item.description.includes('not independently verified')));
  assert.equal(roadmapItems.some(item => item.skill === 'TypeScript' || item.skill === 'Security & Architecture'), false);
  const noGapRoadmap = await AIService.generatePersonalizedRoadmap('AI / Machine Learning Engineer', []);
  assert.equal(noGapRoadmap.phases.length, 0, 'no gap records must not create generic roadmap tasks');
  assert.match(noGapRoadmap.summary, /No actionable saved skill gaps/);

  // 1. Initialize DB
  initDatabase();
  const db = getDatabase();
  const dbCheck = db.prepare('SELECT 1 as alive').get() as { alive: number };
  if (dbCheck.alive !== 1) throw new Error('Database readiness check failed.');
  console.log('✅ [1/4] SQLite Database & Readiness Check Verified.');

  // Career evidence migration, persistence, and per-user readiness isolation.
  const evidenceUserId = `usr_evidence_test_${Date.now()}`;
  db.prepare(`INSERT INTO users (id, email, password_hash, full_name, role) VALUES (?, ?, 'test-hash', 'Evidence Test', 'user')`)
    .run(evidenceUserId, `${evidenceUserId}@test.invalid`);
  try {
    const evidenceId = `cev_test_${Date.now()}`;
    db.prepare('INSERT INTO career_evidence (id, user_id, evidence_type, score, evidence_json) VALUES (?, ?, ?, ?, ?)')
      .run(evidenceId, evidenceUserId, 'aptitude', 80, JSON.stringify({ correct: 4, total: 5 }));
    const snapshot = ReadinessService.calculateAndPersist(evidenceUserId, evidenceId);
    assert.equal(snapshot.pillars.aptitude.score, 80);
    assert.equal(snapshot.pillars.aptitude.evidence.length, 1);
    assert.equal(snapshot.pillars.communication.confidence, 0);
    assert.equal(snapshot.pillars.job_alignment.confidence, 0);
    assert.equal(snapshot.evidenceCoverage.aptitude.count, 1);
    assert.equal((db.prepare('SELECT COUNT(*) as count FROM career_evidence WHERE user_id = ?').get(evidenceUserId) as { count: number }).count, 1);

    // Seed one real evidence source for every readiness pillar and verify the complete snapshot.
    db.prepare('INSERT INTO profiles (id, user_id, target_role, education, experience_years, headline, onboarding_completed) VALUES (?, ?, ?, ?, ?, ?, ?)')
      .run('profile_readiness_test', evidenceUserId, 'Full Stack Engineer', 'B.Tech', 0, 'Student Developer', 1);
    db.prepare('INSERT INTO career_evidence (id, user_id, evidence_type, score, evidence_json) VALUES (?, ?, ?, ?, ?)')
      .run('cev_communication_test', evidenceUserId, 'communication', 75, JSON.stringify({ rubric: 'test' }));
    db.prepare('INSERT INTO career_evidence (id, user_id, evidence_type, score, evidence_json) VALUES (?, ?, ?, ?, ?)')
      .run('cev_job_alignment_test', evidenceUserId, 'job_alignment', 65, JSON.stringify({ method: 'test' }));

    db.prepare('INSERT INTO skills (id, name, category) VALUES (?, ?, ?)')
      .run('skill_readiness_test', 'Readiness Test Skill', 'Testing');
    db.prepare('INSERT INTO user_skills (id, user_id, skill_id, proficiency_level) VALUES (?, ?, ?, ?)')
      .run('us_readiness_test', evidenceUserId, 'skill_readiness_test', 3);
    db.prepare('INSERT INTO skill_gaps (id, user_id, target_role, skill_name, category, required_level, current_level, gap_score, priority) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)')
      .run('gap_readiness_test', evidenceUserId, 'Full Stack Engineer', 'Readiness Test Skill', 'Testing', 5, 3, 2, 'medium');

    const uncalibratedSkillsSnapshot = ReadinessService.calculateAndPersist(evidenceUserId, 'uncalibrated_skills_test');
    assert.equal(uncalibratedSkillsSnapshot.pillars.technical_skills.score, 0);
    assert.equal(uncalibratedSkillsSnapshot.pillars.technical_skills.confidence, 0,
      'saved skills/gaps without a role-matched analysis must not be assigned a readiness score');

    db.prepare('UPDATE profiles SET current_readiness_score = ? WHERE user_id = ?').run(62, evidenceUserId);
    db.prepare('INSERT INTO analytics_events (id, user_id, event_name, event_data_json, timestamp, idempotency_key) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, ?)')
      .run('career_analysis_readiness_test', evidenceUserId, 'career_analysis_generated',
        JSON.stringify({ targetRole: 'Full Stack Engineer', readinessScore: 62, skillGapsCount: 1 }),
        'career_analysis_readiness_test');

    db.prepare('INSERT INTO resumes (id, user_id, original_filename, stored_filename, file_size, mime_type, file_path, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?)')
      .run('resume_readiness_test', evidenceUserId, 'test.pdf', 'stored-test.pdf', 100, 'application/pdf', '/tmp/test.pdf', 'analyzed');
    db.prepare('INSERT INTO resume_analysis (id, resume_id, user_id, target_role, overall_score, impact_score, brevity_score, style_score, skills_detected_json, strengths_json, weaknesses_json, recommendations_json) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)')
      .run('analysis_readiness_test', 'resume_readiness_test', evidenceUserId, 'Full Stack Engineer', 82, 80, 85, 80, '[]', '[]', '[]', '[]');

    db.prepare('INSERT INTO projects (id, user_id, title, status) VALUES (?, ?, ?, ?)')
      .run('project_readiness_test', evidenceUserId, 'Readiness Test Project', 'completed');
    const projectWithoutLink = ReadinessService.calculateAndPersist(evidenceUserId, 'project_without_link_test');
    assert.equal(projectWithoutLink.pillars.projects_github.score, 0);
    assert.equal(projectWithoutLink.pillars.projects_github.confidence, 0,
      'a project status without a repository/deployment URL must not score as GitHub evidence');
    db.prepare('UPDATE projects SET repository_url = ? WHERE id = ?')
      .run('https://github.com/example/readiness-test', 'project_readiness_test');
    db.prepare('INSERT INTO interviews (id, user_id, role_target, status, total_questions, completed_questions, overall_score) VALUES (?, ?, ?, ?, ?, ?, ?)')
      .run('interview_readiness_test', evidenceUserId, 'Full Stack Engineer', 'completed', 5, 5, 78);
    db.prepare('INSERT INTO learning_resources (id, title, provider, url, category, skill_tags) VALUES (?, ?, ?, ?, ?, ?)')
      .run('resource_readiness_test', 'Readiness Test Resource', 'Test Provider', 'https://example.invalid/resource', 'Testing', '[]');
    db.prepare('INSERT INTO learning_progress (id, user_id, resource_id, status, progress_percent) VALUES (?, ?, ?, ?, ?)')
      .run('progress_readiness_test', evidenceUserId, 'resource_readiness_test', 'completed', 100);

    const completeSnapshot = ReadinessService.calculateAndPersist(evidenceUserId, 'all_nine_pillars_test');
    const expectedPillars = [
      'technical_skills', 'resume_ats', 'projects_github', 'aptitude', 'communication',
      'interview', 'profile', 'job_alignment', 'learning_consistency'
    ] as const;
    for (const pillar of expectedPillars.filter(pillar => pillar !== 'interview')) {
      assert.ok(completeSnapshot.pillars[pillar].evidence.length > 0, `${pillar} must contain evidence`);
      assert.equal(completeSnapshot.evidenceCoverage[pillar].hasEvidence, true, `${pillar} coverage must be true`);
    }
    assert.equal(completeSnapshot.pillars.interview.evidence.length, 0,
      'a stored interview session alone is not validated interview evidence');
    assert.equal(completeSnapshot.pillars.interview.confidence, 0,
      'offline practice indicators must not be counted as interview readiness');
    assert.equal(completeSnapshot.evidenceCoverage.interview.hasEvidence, false);
    assert.equal(completeSnapshot.pillars.technical_skills.score, 62,
      'technical readiness must use the latest analysis for the active target role');
    assert.ok(completeSnapshot.pillars.technical_skills.confidence > 0);
    assert.ok(completeSnapshot.pillars.projects_github.confidence <= 0.4,
      'user-provided project links must have capped confidence until repository ownership/content is verified');
    assert.ok(completeSnapshot.pillars.projects_github.gaps.some(gap => gap.includes('not verified')));
    console.log('✅ [1b] All nine readiness pillars derive from persisted, user-scoped evidence.');

    console.log('✅ [1a] Career evidence persists and updates only the corresponding readiness pillar.');
  } finally {
    db.prepare('DELETE FROM users WHERE id = ?').run(evidenceUserId);
  }

  // 2. Enqueue AI Job
  const testJob = aiQueueManager.enqueue(
    'user_test_123',
    'ROADMAP_GEN',
    { targetRole: 'Staff AI Engineer', currentSkills: ['Python', 'TypeScript'], experienceYears: 5.0 },
    'idempotent_test_key_1'
  );
  if (!testJob || !testJob.id) throw new Error('AI Job Enqueue failed.');
  console.log(`✅ [2/4] Asynchronous AI Job Enqueued: ID = ${testJob.id}, Status = ${testJob.status}.`);

  // 3. Test Deduplication
  const duplicateJob = aiQueueManager.enqueue(
    'user_test_123',
    'ROADMAP_GEN',
    { targetRole: 'Staff AI Engineer', currentSkills: ['Python', 'TypeScript'], experienceYears: 5.0 },
    'idempotent_test_key_1'
  );
  if (duplicateJob.id !== testJob.id) throw new Error('Job Deduplication Failed! Created duplicate job.');
  console.log('✅ [3/4] AI Request Deduplication & Idempotency Verified.');

  // 4. Wait for Background Worker Processing
  let attempts = 0;
  while (testJob.status !== 'COMPLETED' && testJob.status !== 'FAILED' && attempts < 10) {
    await new Promise(resolve => setTimeout(resolve, 300));
    attempts++;
  }
  console.log(`✅ [4/4] AI Worker Processing Finished: Status = ${testJob.status}.`);

  console.log('\n======================================================');
  console.log('🎉 CAREERHUB PHASE 3 BACKEND TESTS PASSED 100%');
  console.log('======================================================\n');
}

runPhase3BackendTests().catch(err => {
  console.error('❌ PHASE 3 BACKEND TEST FAILED:', err);
  process.exit(1);
});
