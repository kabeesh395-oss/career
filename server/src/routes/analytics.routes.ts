import { Router, Response } from 'express';
import { z } from 'zod';
import { authenticate, AuthenticatedRequest } from '../middleware/auth.js';
import { AnalyticsService } from '../services/analytics.service.js';

const router = Router();
router.use(authenticate);

export const TrackEventSchema = z.object({
  eventName: z.string().trim().min(1, 'Event name is required').max(80, 'Event name must be 80 characters or fewer'),
  eventData: z.record(z.string(), z.unknown()).optional().refine(
    data => {
      if (data === undefined) return true;
      const serialized = JSON.stringify(data);
      return serialized !== undefined && Buffer.byteLength(serialized, 'utf8') <= 8192;
    },
    'Event data must not exceed 8 KiB'
  ),
  idempotencyKey: z.string().max(128, 'Idempotency key must be 128 characters or fewer').optional()
});

// GET /api/analytics/dashboard
router.get('/dashboard', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const analytics = AnalyticsService.getUserDashboardAnalytics(userId);
    return res.json({ analytics });
  } catch (err) {
    next(err);
  }
});

// POST /api/analytics/event
router.post('/event', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const { eventName, eventData, idempotencyKey } = TrackEventSchema.parse(req.body);

    AnalyticsService.trackEvent(userId, eventName, eventData || {}, idempotencyKey);
    return res.status(201).json({ success: true });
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
