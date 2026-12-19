import { Router, Response } from 'express';
import crypto from 'crypto';
import { z } from 'zod';
import { authenticate, AuthenticatedRequest } from '../middleware/auth.js';
import { getDatabase } from '../db/database.js';
import { ReadinessService } from '../services/readiness.service.js';

const router = Router();
router.use(authenticate);

const aptitudeQuestions = [
  { id: 'q1', prompt: 'A notebook costs ₹80 after a 20% discount. What was its original price?', options: ['₹90', '₹96', '₹100', '₹120'], answer: '₹100', explanation: '₹80 is 80% of the original price, so ₹80 ÷ 0.8 = ₹100.' },
  { id: 'q2', prompt: 'Find the next number: 3, 6, 12, 24, __', options: ['30', '36', '42', '48'], answer: '48', explanation: 'Each term is multiplied by 2.' },
  { id: 'q3', prompt: 'All analysts are graduates. Some graduates are designers. Which statement must be true?', options: ['All analysts are designers', 'Some designers are analysts', 'All analysts are graduates', 'No graduates are analysts'], answer: 'All analysts are graduates', explanation: 'This is the only statement guaranteed by the first premise.' },
  { id: 'q4', prompt: 'A train travels 150 km in 3 hours. What is its average speed?', options: ['30 km/h', '45 km/h', '50 km/h', '60 km/h'], answer: '50 km/h', explanation: 'Average speed = distance ÷ time = 150 ÷ 3.' },
  { id: 'q5', prompt: 'If CODE is written as DPEF by shifting each letter one place forward, how is AI written?', options: ['BJ', 'BH', 'CJ', 'AJ'], answer: 'BJ', explanation: 'A becomes B and I becomes J.' }
] as const;

const expectedAptitudeAnswerIds = aptitudeQuestions.map(question => question.id);

export const AptitudeSchema = z.object({
  answers: z.record(z.string(), z.string()).refine(
    value => expectedAptitudeAnswerIds.every(id => Object.hasOwn(value, id))
      && Object.keys(value).every(id => expectedAptitudeAnswerIds.includes(id as typeof expectedAptitudeAnswerIds[number])),
    'Submit exactly one answer for each of the five questions.'
  )
});

const CommunicationSchema = z.object({
  response: z.string().trim().min(40).max(5000)
});

const JobAlignmentSchema = z.object({
  targetRole: z.string().trim().min(2).max(120),
  jobDescription: z.string().trim().min(100).max(12000)
});

function saveEvidence(userId: string, type: 'aptitude' | 'communication' | 'job_alignment', score: number, evidence: Record<string, unknown>) {
  const db = getDatabase();
  const id = `cev_${Date.now()}_${crypto.randomBytes(5).toString('hex')}`;
  db.prepare('INSERT INTO career_evidence (id, user_id, evidence_type, score, evidence_json) VALUES (?, ?, ?, ?, ?)')
    .run(id, userId, type, Math.max(0, Math.min(100, Math.round(score))), JSON.stringify(evidence));
  const snapshot = ReadinessService.calculateAndPersist(userId, `career_evidence_${id}`);
  return { id, score: Math.max(0, Math.min(100, Math.round(score))), evidence, readiness: snapshot };
}

// GET /api/assessments/aptitude/questions — answer key is never sent to clients.
router.get('/aptitude/questions', (_req, res) => {
  return res.json({ questions: aptitudeQuestions.map(({ id, prompt, options }) => ({ id, prompt, options })) });
});

// POST /api/assessments/aptitude — five-question scored attempt.
router.post('/aptitude', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const parsed = AptitudeSchema.safeParse(req.body);
    if (!parsed.success) return res.status(422).json({ error: { code: 'VALIDATION_ERROR', message: 'Submit one answer for each of the five questions.' } });
    const correct = aptitudeQuestions.filter(question => parsed.data.answers[question.id] === question.answer);
    const score = Math.round((correct.length / aptitudeQuestions.length) * 100);
    const evidence = {
      correct: correct.length,
      total: aptitudeQuestions.length,
      questionResults: aptitudeQuestions.map(question => ({
        questionId: question.id,
        correct: parsed.data.answers[question.id] === question.answer,
        explanation: question.explanation
      }))
    };
    return res.status(201).json(saveEvidence(req.user!.id, 'aptitude', score, evidence));
  } catch (err) { next(err); }
});

// POST /api/assessments/communication — transparent structural self-practice rubric, not an AI language-quality claim.
router.post('/communication', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const parsed = CommunicationSchema.safeParse(req.body);
    if (!parsed.success) return res.status(422).json({ error: { code: 'VALIDATION_ERROR', message: 'Enter at least 40 characters (maximum 5,000).' } });
    const response = parsed.data.response;
    const words = response.split(/\s+/).filter(Boolean);
    const lower = response.toLowerCase();
    const criteria = [
      { id: 'length', label: 'Response has 80–250 words', passed: words.length >= 80 && words.length <= 250, points: 25 },
      { id: 'structure', label: 'Uses a situation/task/action/result structure', passed: ['situation', 'task', 'action', 'result'].filter(term => lower.includes(term)).length >= 3, points: 25 },
      { id: 'ownership', label: 'Uses first-person ownership language', passed: /\b(i|my|we|our)\b/.test(lower), points: 25 },
      { id: 'outcome', label: 'Includes a measurable outcome or concrete result', passed: /\b(\d+%?|increased|reduced|improved|saved|delivered|completed|launched)\b/.test(lower), points: 25 }
    ];
    const score = criteria.reduce((total, criterion) => total + (criterion.passed ? criterion.points : 0), 0);
    const evidence = { rubric: 'communication-structure-v1', wordCount: words.length, criteria };
    return res.status(201).json(saveEvidence(req.user!.id, 'communication', score, evidence));
  } catch (err) { next(err); }
});

// POST /api/assessments/job-alignment — compare a supplied JD against the user's recorded skills, without inventing requirements.
router.post('/job-alignment', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const parsed = JobAlignmentSchema.safeParse(req.body);
    if (!parsed.success) return res.status(422).json({ error: { code: 'VALIDATION_ERROR', message: 'Provide a target role and a job description of at least 100 characters.' } });
    const db = getDatabase();
    const description = parsed.data.jobDescription.toLowerCase();
    const catalog = db.prepare('SELECT id, name, category FROM skills ORDER BY name').all() as Array<{ id: string; name: string; category: string }>;
    const required = catalog.filter(skill => {
      const name = skill.name.toLowerCase();
      return description.includes(name) || (name.includes('/') && name.split('/').some(part => part.trim().length > 2 && description.includes(part.trim())));
    });
    if (required.length === 0) return res.status(422).json({ error: { code: 'NO_RECOGNIZED_SKILLS', message: 'No skills from the Career Hub catalogue were detected. Add recognizable skill names (for example Python, SQL, React, or AWS) to the job description.' } });
    const owned = new Set((db.prepare('SELECT skill_id FROM user_skills WHERE user_id = ?').all(req.user!.id) as Array<{ skill_id: string }>).map(row => row.skill_id));
    const matched = required.filter(skill => owned.has(skill.id));
    const missing = required.filter(skill => !owned.has(skill.id));
    const score = Math.round((matched.length / required.length) * 100);
    const evidence = {
      targetRole: parsed.data.targetRole,
      matchedSkills: matched.map(skill => skill.name),
      missingSkills: missing.map(skill => skill.name),
      recognizedRequirementCount: required.length,
      matchedCount: matched.length,
      missingCount: missing.length,
      method: 'Exact case-insensitive matching against the Career Hub skill catalogue and the user\'s recorded skills. This is a keyword overlap estimate, not an ATS or semantic evaluation.'
    };
    const result = saveEvidence(req.user!.id, 'job_alignment', score, evidence);
    return res.status(201).json(result);
  } catch (err) { next(err); }
});

// GET /api/assessments/history — latest evidence owned by the authenticated user.
router.get('/history', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const rows = getDatabase().prepare(
      'SELECT id, evidence_type, score, evidence_json, created_at FROM career_evidence WHERE user_id = ? ORDER BY created_at DESC LIMIT 30'
    ).all(req.user!.id) as Array<{ id: string; evidence_type: string; score: number; evidence_json: string; created_at: string }>;
    return res.json({ attempts: rows.map(row => ({ id: row.id, type: row.evidence_type, score: row.score, evidence: JSON.parse(row.evidence_json), createdAt: row.created_at })) });
  } catch (err) { next(err); }
});

export default router;
