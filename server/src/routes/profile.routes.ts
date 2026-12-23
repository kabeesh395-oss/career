import { Router, Response } from 'express';
import { z } from 'zod';
import crypto from 'crypto';
import { getDatabase } from '../db/database.js';
import { authenticate, AuthenticatedRequest } from '../middleware/auth.js';
import { AnalyticsService } from '../services/analytics.service.js';
import { AIService } from '../services/ai.service.js';

const router = Router();
router.use(authenticate);

const ProfileUpdateSchema = z.object({
  headline: z.string().trim().max(160).optional(),
  bio: z.string().trim().max(2000).optional(),
  location: z.string().trim().max(120).optional(),
  education: z.string().trim().max(500).optional(),
  experience_years: z.number().min(0).max(50).optional(),
  target_role: z.string().trim().min(2, 'Target role is required').max(120).optional(),
  target_industry: z.string().trim().max(120).optional(),
  target_salary: z.string().trim().max(80).optional()
});

const AddSkillSchema = z.object({
  skillId: z.string().trim().min(1, 'Skill ID is required').max(128),
  proficiencyLevel: z.number().int().min(1).max(5)
});

const WorkExperienceSchema = z.object({
  companyName: z.string().trim().min(1).max(120),
  jobTitle: z.string().trim().min(1).max(120),
  employmentType: z.enum(['full_time', 'part_time', 'contract', 'internship', 'freelance', 'volunteer', 'other']).optional(),
  location: z.string().trim().max(120).optional(),
  startDate: z.string().regex(/^\d{4}-(0[1-9]|1[0-2])$/, 'Start date must use YYYY-MM format'),
  endDate: z.string().regex(/^\d{4}-(0[1-9]|1[0-2])$/, 'End date must use YYYY-MM format').nullable().optional(),
  isCurrent: z.boolean().default(false),
  description: z.string().trim().max(3000).optional()
}).superRefine((value, context) => {
  if (value.isCurrent && value.endDate) {
    context.addIssue({ code: 'custom', path: ['endDate'], message: 'Current roles must not have an end date.' });
  }
  if (!value.isCurrent && !value.endDate) {
    context.addIssue({ code: 'custom', path: ['endDate'], message: 'An end date is required for past roles.' });
  }
  if (value.endDate && value.endDate < value.startDate) {
    context.addIssue({ code: 'custom', path: ['endDate'], message: 'End date cannot be earlier than start date.' });
  }
});

const OnboardingSchema = z.object({
  targetRole: z.string().trim().min(2).max(120),
  experienceYears: z.number().min(0).max(50).default(0),
  selectedSkillIds: z.array(z.string().trim().min(1).max(128)).max(100).default([])
});

// GET /api/profile
router.get('/', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const db = getDatabase();

    const profile = db.prepare('SELECT * FROM profiles WHERE user_id = ?').get(userId);
    const goals = db.prepare('SELECT * FROM career_goals WHERE user_id = ? ORDER BY created_at DESC').all(userId);
    const workExperience = db.prepare('SELECT * FROM work_experiences WHERE user_id = ? ORDER BY start_date DESC, created_at DESC').all(userId);
    
    // User skills joined with canonical skill metadata
    const skills = db.prepare(`
      SELECT us.id, us.skill_id, us.proficiency_level, us.verified, us.source, s.name, s.category, s.demand_weight
      FROM user_skills us
      JOIN skills s ON us.skill_id = s.id
      WHERE us.user_id = ?
      ORDER BY us.proficiency_level DESC
    `).all(userId);

    return res.json({
      profile,
      goals,
      skills,
      workExperience
    });
  } catch (err) {
    next(err);
  }
});

// PUT /api/profile
router.put('/', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const body = ProfileUpdateSchema.parse(req.body);
    const db = getDatabase();

    const existing = db.prepare('SELECT id FROM profiles WHERE user_id = ?').get(userId);
    if (!existing) {
      const profileId = `prf_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;
      db.prepare(`
        INSERT INTO profiles (id, user_id, headline, bio, location, education, experience_years, target_role, target_industry, target_salary, updated_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
      `).run(
        profileId,
        userId,
        body.headline || '',
        body.bio || '',
        body.location || '',
        body.education || '',
        body.experience_years ?? 0,
        body.target_role || null,
        body.target_industry || null,
        body.target_salary || ''
      );
    } else {
      db.prepare(`
        UPDATE profiles
        SET headline = COALESCE(?, headline),
            bio = COALESCE(?, bio),
            location = COALESCE(?, location),
            education = COALESCE(?, education),
            experience_years = COALESCE(?, experience_years),
            target_role = COALESCE(?, target_role),
            target_industry = COALESCE(?, target_industry),
            target_salary = COALESCE(?, target_salary),
            updated_at = CURRENT_TIMESTAMP
        WHERE user_id = ?
      `).run(
        body.headline ?? null,
        body.bio ?? null,
        body.location ?? null,
        body.education ?? null,
        body.experience_years ?? null,
        body.target_role ?? null,
        body.target_industry ?? null,
        body.target_salary ?? null,
        userId
      );
    }

    const updatedProfile = db.prepare('SELECT * FROM profiles WHERE user_id = ?').get(userId);
    AnalyticsService.trackEvent(userId, 'profile_updated', { target_role: body.target_role });

    return res.json({ profile: updatedProfile });
  } catch (err: any) {
    if (err.name === 'ZodError') {
      return res.status(422).json({
        error: { code: 'VALIDATION_ERROR', message: err.issues.map((e: any) => e.message).join(', ') }
      });
    }
    next(err);
  }
});

// GET /api/profile/work-experience
router.get('/work-experience', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const entries = getDatabase().prepare(
      'SELECT * FROM work_experiences WHERE user_id = ? ORDER BY start_date DESC, created_at DESC'
    ).all(req.user!.id);
    return res.json({ workExperience: entries });
  } catch (err) { next(err); }
});

// POST /api/profile/work-experience
router.post('/work-experience', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const body = WorkExperienceSchema.parse(req.body);
    const db = getDatabase();
    const id = `work_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;
    db.prepare(`
      INSERT INTO work_experiences
        (id, user_id, company_name, job_title, employment_type, location, start_date, end_date, is_current, description)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    `).run(
      id, req.user!.id, body.companyName, body.jobTitle, body.employmentType ?? null,
      body.location ?? null, body.startDate, body.isCurrent ? null : body.endDate ?? null,
      body.isCurrent ? 1 : 0, body.description ?? null
    );
    AnalyticsService.trackEvent(req.user!.id, 'work_experience_added', { workExperienceId: id });
    const entry = db.prepare('SELECT * FROM work_experiences WHERE id = ? AND user_id = ?').get(id, req.user!.id);
    return res.status(201).json({ workExperience: entry });
  } catch (err: any) {
    if (err.name === 'ZodError') return res.status(422).json({
      error: { code: 'VALIDATION_ERROR', message: err.issues.map((issue: any) => issue.message).join(', ') }
    });
    next(err);
  }
});

// PUT /api/profile/work-experience/:id
router.put('/work-experience/:id', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const body = WorkExperienceSchema.parse(req.body);
    const db = getDatabase();
    const result = db.prepare(`
      UPDATE work_experiences SET
        company_name = ?, job_title = ?, employment_type = ?, location = ?,
        start_date = ?, end_date = ?, is_current = ?, description = ?, updated_at = CURRENT_TIMESTAMP
      WHERE id = ? AND user_id = ?
    `).run(
      body.companyName, body.jobTitle, body.employmentType ?? null, body.location ?? null,
      body.startDate, body.isCurrent ? null : body.endDate ?? null, body.isCurrent ? 1 : 0,
      body.description ?? null, req.params.id, req.user!.id
    );
    if (!result.changes) return res.status(404).json({ error: { code: 'WORK_EXPERIENCE_NOT_FOUND', message: 'Work experience entry not found.' } });
    const entry = db.prepare('SELECT * FROM work_experiences WHERE id = ? AND user_id = ?').get(req.params.id, req.user!.id);
    return res.json({ workExperience: entry });
  } catch (err: any) {
    if (err.name === 'ZodError') return res.status(422).json({
      error: { code: 'VALIDATION_ERROR', message: err.issues.map((issue: any) => issue.message).join(', ') }
    });
    next(err);
  }
});

// DELETE /api/profile/work-experience/:id
router.delete('/work-experience/:id', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const result = getDatabase().prepare('DELETE FROM work_experiences WHERE id = ? AND user_id = ?')
      .run(req.params.id, req.user!.id);
    if (!result.changes) return res.status(404).json({ error: { code: 'WORK_EXPERIENCE_NOT_FOUND', message: 'Work experience entry not found.' } });
    return res.json({ success: true });
  } catch (err) { next(err); }
});

// POST /api/profile/skills (Upsert user skill)
router.post('/skills', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const { skillId, proficiencyLevel } = AddSkillSchema.parse(req.body);
    const db = getDatabase();

    const skillExists = db.prepare('SELECT id FROM skills WHERE id = ?').get(skillId);
    if (!skillExists) {
      return res.status(404).json({
        error: { code: 'SKILL_NOT_FOUND', message: `Canonical skill with ID ${skillId} does not exist.` }
      });
    }

    const id = `usk_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;
    db.prepare(`
      INSERT INTO user_skills (id, user_id, skill_id, proficiency_level, verified, source, updated_at)
      VALUES (?, ?, ?, ?, 0, 'self_reported', CURRENT_TIMESTAMP)
      ON CONFLICT(user_id, skill_id) DO UPDATE SET
        proficiency_level = excluded.proficiency_level,
        verified = CASE
          WHEN user_skills.verified = 1 AND user_skills.source NOT IN ('self_reported', 'onboarding') THEN 1
          ELSE 0
        END,
        source = CASE
          WHEN user_skills.verified = 1 AND user_skills.source NOT IN ('self_reported', 'onboarding') THEN user_skills.source
          ELSE excluded.source
        END,
        updated_at = CURRENT_TIMESTAMP
    `).run(id, userId, skillId, proficiencyLevel);

    const userSkills = db.prepare(`
      SELECT us.id, us.skill_id, us.proficiency_level, us.verified, us.source, s.name, s.category, s.demand_weight
      FROM user_skills us
      JOIN skills s ON us.skill_id = s.id
      WHERE us.user_id = ?
      ORDER BY us.proficiency_level DESC
    `).all(userId);

    AnalyticsService.trackEvent(userId, 'skill_added', { skillId, proficiencyLevel });

    return res.status(201).json({ skills: userSkills });
  } catch (err: any) {
    if (err.name === 'ZodError') {
      return res.status(422).json({
        error: { code: 'VALIDATION_ERROR', message: err.issues.map((e: any) => e.message).join(', ') }
      });
    }
    next(err);
  }
});

// DELETE /api/profile/skills/:skillId
router.delete('/skills/:skillId', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const { skillId } = req.params;
    const db = getDatabase();

    db.prepare('DELETE FROM user_skills WHERE user_id = ? AND (skill_id = ? OR id = ?)').run(userId, skillId, skillId);

    const userSkills = db.prepare(`
      SELECT us.id, us.skill_id, us.proficiency_level, us.verified, us.source, s.name, s.category, s.demand_weight
      FROM user_skills us
      JOIN skills s ON us.skill_id = s.id
      WHERE us.user_id = ?
      ORDER BY us.proficiency_level DESC
    `).all(userId);

    return res.json({ skills: userSkills });
  } catch (err) {
    next(err);
  }
});

// POST /api/profile/onboarding
router.post('/onboarding', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const { targetRole, experienceYears, selectedSkillIds } = OnboardingSchema.parse(req.body);
    if (!AIService.getSupportedRoles().includes(targetRole)) {
      return res.status(422).json({
        error: { code: 'UNSUPPORTED_TARGET_ROLE', message: 'Choose a target role from the supported role catalog.' }
      });
    }
    const db = getDatabase();
    const resolvedRole = targetRole;

    for (const skillId of selectedSkillIds) {
      const skillExists = db.prepare('SELECT id FROM skills WHERE id = ?').get(skillId);
      if (!skillExists) {
        return res.status(422).json({
          error: { code: 'UNKNOWN_SKILL', message: 'One or more selected skills are not in the canonical skill catalog.' }
        });
      }
    }

    const onboardingTx = db.transaction(() => {
      db.prepare(`
        UPDATE profiles
        SET target_role = ?, experience_years = ?, onboarding_completed = 1, updated_at = CURRENT_TIMESTAMP
        WHERE user_id = ?
      `).run(resolvedRole, experienceYears, userId);

      for (const skillId of selectedSkillIds) {
        const id = `usk_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;
        db.prepare(`
          INSERT INTO user_skills (id, user_id, skill_id, proficiency_level, verified, source, updated_at)
          VALUES (?, ?, ?, 3, 0, 'onboarding', CURRENT_TIMESTAMP)
          ON CONFLICT(user_id, skill_id) DO UPDATE SET
            verified = CASE
              WHEN user_skills.verified = 1 AND user_skills.source NOT IN ('self_reported', 'onboarding') THEN 1
              ELSE 0
            END,
            source = CASE
              WHEN user_skills.verified = 1 AND user_skills.source NOT IN ('self_reported', 'onboarding') THEN user_skills.source
              ELSE 'onboarding'
            END,
            updated_at = CURRENT_TIMESTAMP
        `).run(id, userId, skillId);
      }
    });

    onboardingTx();

    AnalyticsService.trackEvent(userId, 'onboarding_completed', { targetRole: resolvedRole, experienceYears });

    const updatedProfile = db.prepare('SELECT * FROM profiles WHERE user_id = ?').get(userId);
    const skills = db.prepare('SELECT skill_id, proficiency_level, verified, source FROM user_skills WHERE user_id = ?').all(userId);
    return res.json({ profile: updatedProfile, skills });
  } catch (err: any) {
    if (err.name === 'ZodError') {
      return res.status(422).json({
        error: { code: 'VALIDATION_ERROR', message: err.issues.map((issue: any) => issue.message).join(', ') }
      });
    }
    next(err);
  }
});

export default router;
