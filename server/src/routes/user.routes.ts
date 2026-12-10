import { Router, Response } from 'express';
import bcrypt from 'bcryptjs';
import { z } from 'zod';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { authenticate, AuthenticatedRequest } from '../middleware/auth.js';
import { getDatabase } from '../db/database.js';

const router = Router();
const __filename = fileURLToPath(import.meta.url);
const UPLOAD_DIR = path.resolve(path.dirname(__filename), '../../uploads/resumes');

// Delete User Account & All Associated Data (GDPR / Privacy Compliance)
router.delete('/delete', authenticate, async (req: AuthenticatedRequest, res: Response) => {
  const userId = req.user?.id;
  if (!userId) {
    return res.status(401).json({ error: { code: 'UNAUTHORIZED', message: 'Authentication required' } });
  }

  const db = getDatabase();

  try {
    const body = z.object({ password: z.string().min(1).max(128) }).safeParse(req.body);
    if (!body.success) {
      return res.status(422).json({ error: { code: 'PASSWORD_REQUIRED', message: 'Enter your current password to permanently delete this account.' } });
    }
    const account = db.prepare('SELECT password_hash FROM users WHERE id = ?').get(userId) as { password_hash: string } | undefined;
    if (!account || !(await bcrypt.compare(body.data.password, account.password_hash))) {
      return res.status(401).json({ error: { code: 'INVALID_CREDENTIALS', message: 'Current password is incorrect.' } });
    }

    const resumeFiles = db.prepare('SELECT file_path FROM resumes WHERE user_id = ?').all(userId) as Array<{ file_path: string }>;

    const deleteTransaction = db.transaction((uid: string) => {
      // Cascading deletion
      db.prepare('DELETE FROM resume_analysis WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM resumes WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM roadmap_items WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM roadmaps WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM projects WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM interview_answers WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM interview_questions WHERE interview_id IN (SELECT id FROM interviews WHERE user_id = ?)').run(uid);
      db.prepare('DELETE FROM interviews WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM learning_progress WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM user_skills WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM skill_gaps WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM career_goals WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM integrations WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM analytics_events WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM ai_generation_cache WHERE user_id = ?').run(uid);
      db.prepare('DELETE FROM profiles WHERE user_id = ?').run(uid);
      const userResult = db.prepare('DELETE FROM users WHERE id = ?').run(uid);

      return userResult.changes;
    });

    const changes = deleteTransaction(userId);
    if (changes === 0) {
      return res.status(404).json({ error: { code: 'USER_NOT_FOUND', message: 'User account not found.' } });
    }

    for (const resume of resumeFiles) {
      const filePath = path.resolve(resume.file_path);
      if (path.dirname(filePath) !== UPLOAD_DIR) {
        console.error(`[Privacy] Refusing to delete resume outside upload directory for user ${userId}.`);
        continue;
      }
      try {
        fs.unlinkSync(filePath);
      } catch (fileError: any) {
        if (fileError?.code !== 'ENOENT') {
          console.error(`[Privacy] Failed to delete resume file for user ${userId}.`);
        }
      }
    }

    console.log(`[Privacy] User ${userId} and all associated data permanently erased.`);
    return res.json({
      success: true,
      deletedUserId: userId,
      message: 'User account and all associated career records permanently deleted.',
      timestamp: new Date().toISOString()
    });
  } catch (err: any) {
    console.error('[Privacy] Account deletion failed:', err);
    return res.status(500).json({ error: { code: 'DELETION_FAILED', message: 'Unable to delete the account at this time.' } });
  }
});

export default router;
