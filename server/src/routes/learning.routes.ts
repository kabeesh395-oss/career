import { Router, Response } from 'express';
import { z } from 'zod';
import crypto from 'crypto';
import { getDatabase } from '../db/database.js';
import { authenticate, AuthenticatedRequest } from '../middleware/auth.js';
import { AnalyticsService } from '../services/analytics.service.js';

const router = Router();
router.use(authenticate);

const UpdateProgressSchema = z.object({
  resourceId: z.string().min(1, 'Resource ID is required'),
  status: z.enum(['not_started', 'started', 'completed']),
  progressPercent: z.number().int().min(0).max(100).optional()
}).superRefine((value, context) => {
  const percent = value.progressPercent ?? (value.status === 'completed' ? 100 : value.status === 'started' ? 50 : 0);
  const valid = value.status === 'not_started'
    ? percent === 0
    : value.status === 'completed'
      ? percent === 100
      : percent > 0 && percent < 100;
  if (!valid) {
    context.addIssue({
      code: 'custom',
      path: ['progressPercent'],
      message: 'Progress must be 0 for not_started, 1–99 for started, and 100 for completed.'
    });
  }
});

const SprintSchema = z.object({
  title: z.string().trim().min(3).max(100),
  goal: z.string().trim().max(1000).optional().default(''),
  startDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
  endDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
  targetHours: z.number().min(0.5).max(200),
  resourceIds: z.array(z.string().min(1)).min(1).max(20).refine(ids => new Set(ids).size === ids.length, 'Resources must be unique')
}).superRefine((value, context) => {
  const start = Date.parse(`${value.startDate}T00:00:00Z`);
  const end = Date.parse(`${value.endDate}T00:00:00Z`);
  if (!Number.isFinite(start) || new Date(start).toISOString().slice(0, 10) !== value.startDate) {
    context.addIssue({ code: 'custom', path: ['startDate'], message: 'Start date must be a real calendar date.' });
  }
  if (!Number.isFinite(end) || new Date(end).toISOString().slice(0, 10) !== value.endDate) {
    context.addIssue({ code: 'custom', path: ['endDate'], message: 'End date must be a real calendar date.' });
  }
  if (value.endDate < value.startDate) {
    context.addIssue({ code: 'custom', path: ['endDate'], message: 'End date cannot be before start date.' });
  }
});

function getSprintById(userId: string, sprintId: string) {
  const db = getDatabase();
  const sprint = db.prepare('SELECT * FROM learning_sprints WHERE id = ? AND user_id = ?').get(sprintId, userId) as any;
  if (!sprint) return null;
  const resources = db.prepare(`
    SELECT lr.id, lr.title, lr.category, lr.estimated_minutes,
      COALESCE(lp.status, 'not_started') AS user_status,
      COALESCE(lp.progress_percent, 0) AS user_progress
    FROM learning_sprint_resources lsr
    JOIN learning_resources lr ON lr.id = lsr.resource_id
    LEFT JOIN learning_progress lp ON lp.user_id = lsr.user_id AND lp.resource_id = lr.id
    WHERE lsr.sprint_id = ? AND lsr.user_id = ?
    ORDER BY lr.category, lr.title
  `).all(sprintId, userId) as Array<{ id: string; user_status: string; user_progress: number }>;
  const completedCount = resources.filter(resource => resource.user_status === 'completed').length;
  const progressPercent = resources.length ? Math.round(resources.reduce((total, resource) => total + Number(resource.user_progress || 0), 0) / resources.length) : 0;
  const today = new Date().toISOString().slice(0, 10);
  const status = progressPercent === 100 ? 'completed' : today < sprint.start_date ? 'planned' : today > sprint.end_date ? 'overdue' : 'active';
  return { ...sprint, resources, resource_count: resources.length, completed_count: completedCount, progress_percent: progressPercent, status };
}

function validateSprintResources(userId: string, resourceIds: string[]) {
  const placeholders = resourceIds.map(() => '?').join(',');
  const rows = getDatabase().prepare(`SELECT id FROM learning_resources WHERE id IN (${placeholders})`).all(...resourceIds) as Array<{ id: string }>;
  return rows.length === resourceIds.length;
}

// GET /api/learning/sprints
router.get('/sprints', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const rows = getDatabase().prepare('SELECT id FROM learning_sprints WHERE user_id = ? ORDER BY start_date DESC, created_at DESC')
      .all(userId) as Array<{ id: string }>;
    return res.json({ sprints: rows.map(row => getSprintById(userId, row.id)).filter(Boolean) });
  } catch (err) { next(err); }
});

// POST /api/learning/sprints
router.post('/sprints', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const body = SprintSchema.parse(req.body);
    const userId = req.user!.id;
    const db = getDatabase();
    if (!validateSprintResources(userId, body.resourceIds)) {
      return res.status(422).json({ error: { code: 'INVALID_SPRINT_RESOURCES', message: 'One or more selected learning resources do not exist.' } });
    }
    const sprintId = `lsp_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;
    db.transaction(() => {
      db.prepare(`
        INSERT INTO learning_sprints (id, user_id, title, goal, start_date, end_date, target_hours)
        VALUES (?, ?, ?, ?, ?, ?, ?)
      `).run(sprintId, userId, body.title, body.goal, body.startDate, body.endDate, body.targetHours);
      const insertResource = db.prepare('INSERT INTO learning_sprint_resources (sprint_id, user_id, resource_id) VALUES (?, ?, ?)');
      body.resourceIds.forEach(resourceId => insertResource.run(sprintId, userId, resourceId));
    })();
    AnalyticsService.trackEvent(userId, 'learning_sprint_created', { sprintId, resourceCount: body.resourceIds.length });
    return res.status(201).json({ sprint: getSprintById(userId, sprintId) });
  } catch (err: any) {
    if (err.name === 'ZodError') return res.status(422).json({ error: { code: 'VALIDATION_ERROR', message: err.issues.map((issue: any) => issue.message).join(', ') } });
    next(err);
  }
});

// PUT /api/learning/sprints/:id
router.put('/sprints/:id', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const body = SprintSchema.parse(req.body);
    const userId = req.user!.id;
    const db = getDatabase();
    if (!validateSprintResources(userId, body.resourceIds)) {
      return res.status(422).json({ error: { code: 'INVALID_SPRINT_RESOURCES', message: 'One or more selected learning resources do not exist.' } });
    }
    const result = db.transaction(() => {
      const updated = db.prepare(`
        UPDATE learning_sprints SET title = ?, goal = ?, start_date = ?, end_date = ?, target_hours = ?, updated_at = CURRENT_TIMESTAMP
        WHERE id = ? AND user_id = ?
      `).run(body.title, body.goal, body.startDate, body.endDate, body.targetHours, req.params.id, userId);
      if (!updated.changes) return false;
      db.prepare('DELETE FROM learning_sprint_resources WHERE sprint_id = ? AND user_id = ?').run(req.params.id, userId);
      const insertResource = db.prepare('INSERT INTO learning_sprint_resources (sprint_id, user_id, resource_id) VALUES (?, ?, ?)');
      body.resourceIds.forEach(resourceId => insertResource.run(req.params.id, userId, resourceId));
      return true;
    })();
    if (!result) return res.status(404).json({ error: { code: 'SPRINT_NOT_FOUND', message: 'Learning sprint not found.' } });
    return res.json({ sprint: getSprintById(userId, req.params.id) });
  } catch (err: any) {
    if (err.name === 'ZodError') return res.status(422).json({ error: { code: 'VALIDATION_ERROR', message: err.issues.map((issue: any) => issue.message).join(', ') } });
    next(err);
  }
});

// DELETE /api/learning/sprints/:id
router.delete('/sprints/:id', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const result = getDatabase().prepare('DELETE FROM learning_sprints WHERE id = ? AND user_id = ?').run(req.params.id, req.user!.id);
    if (!result.changes) return res.status(404).json({ error: { code: 'SPRINT_NOT_FOUND', message: 'Learning sprint not found.' } });
    return res.json({ success: true });
  } catch (err) { next(err); }
});

// GET /api/learning/resources
router.get('/resources', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const db = getDatabase();

    const resources = db.prepare(`
      SELECT 
        lr.*,
        COALESCE(lp.status, 'not_started') as user_status,
        COALESCE(lp.progress_percent, 0) as user_progress,
        lp.started_at,
        lp.completed_at
      FROM learning_resources lr
      LEFT JOIN learning_progress lp ON lr.id = lp.resource_id AND lp.user_id = ?
      ORDER BY lr.category, lr.title
    `).all(userId);

    return res.json({ resources });
  } catch (err) {
    next(err);
  }
});

// POST /api/learning/progress
router.post('/progress', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const { resourceId, status, progressPercent } = UpdateProgressSchema.parse(req.body);
    const db = getDatabase();

    const resource = db.prepare('SELECT * FROM learning_resources WHERE id = ?').get(resourceId);
    if (!resource) {
      return res.status(404).json({
        error: { code: 'RESOURCE_NOT_FOUND', message: 'Learning resource not found.' }
      });
    }

    const calculatedPercent = progressPercent ?? (status === 'completed' ? 100 : status === 'started' ? 50 : 0);
    const startedAt = status !== 'not_started' ? new Date().toISOString() : null;
    const completedAt = status === 'completed' ? new Date().toISOString() : null;
    const progressId = `lpr_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;

    db.prepare(`
      INSERT INTO learning_progress (id, user_id, resource_id, status, progress_percent, started_at, completed_at, updated_at)
      VALUES (?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
      ON CONFLICT(user_id, resource_id) DO UPDATE SET
        status = excluded.status,
        progress_percent = excluded.progress_percent,
        started_at = CASE
          WHEN excluded.status = 'not_started' THEN NULL
          WHEN learning_progress.status = 'not_started' THEN excluded.started_at
          ELSE learning_progress.started_at
        END,
        completed_at = excluded.completed_at,
        updated_at = CURRENT_TIMESTAMP
    `).run(progressId, userId, resourceId, status, calculatedPercent, startedAt, completedAt);

    if (status === 'completed') {
      AnalyticsService.trackEvent(userId, 'learning_resource_completed', { resourceId, title: (resource as any).title });
    }

    const updated = db.prepare(`
      SELECT 
        lr.*,
        lp.status as user_status,
        lp.progress_percent as user_progress,
        lp.started_at,
        lp.completed_at
      FROM learning_resources lr
      JOIN learning_progress lp ON lr.id = lp.resource_id AND lp.user_id = ?
      WHERE lr.id = ?
    `).get(userId, resourceId);

    return res.json({ resource: updated });
  } catch (err: any) {
    if (err.name === 'ZodError') {
      return res.status(422).json({
        error: { code: 'VALIDATION_ERROR', message: err.issues.map((e: any) => e.message).join(', ') }
      });
    }
    next(err);
  }
});

export default router;
