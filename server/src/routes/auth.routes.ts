import { Router, Response } from 'express';
import bcrypt from 'bcryptjs';
import crypto from 'crypto';
import { z } from 'zod';
import { getDatabase } from '../db/database.js';
import { generateToken, authenticate, AuthenticatedRequest, setAuthCookies, clearAuthCookies } from '../middleware/auth.js';
import { AnalyticsService } from '../services/analytics.service.js';

const router = Router();

// Equalize bcrypt work for unknown accounts to reduce login timing enumeration.
const DUMMY_PASSWORD_HASH = bcrypt.hashSync(crypto.randomBytes(32).toString('hex'), 10);

// Run the same bcrypt work for unknown accounts to reduce email-enumeration timing leaks.
// The hash is process-local and deliberately has no corresponding account.
const DUMMY_PASSWORD_HASH = bcrypt.hashSync(crypto.randomBytes(32).toString('hex'), 10);

const SignupSchema = z.object({
  email: z.string().email('Invalid email address'),
  password: z.string()
    .min(8, 'Password must be at least 8 characters')
    .max(128, 'Password must be 128 characters or fewer')
    .regex(/[A-Za-z]/, 'Password must contain a letter')
    .regex(/[0-9]/, 'Password must contain a number'),
  fullName: z.string().trim().min(2, 'Full name is required').max(120, 'Full name must be 120 characters or fewer')
});

const LoginSchema = z.object({
  email: z.string().email('Invalid email address'),
  password: z.string().min(1, 'Password is required').max(128, 'Password must be 128 characters or fewer')
});

// POST /api/auth/signup
router.post('/signup', async (req, res, next) => {
  try {
    const { email, password, fullName } = SignupSchema.parse(req.body);
    const db = getDatabase();

    const normalizedEmail = email.toLowerCase().trim();

    // Check if user already exists
    const existing = db.prepare('SELECT id FROM users WHERE email = ?').get(normalizedEmail);
    if (existing) {
      return res.status(409).json({
        error: {
          code: 'USER_EXISTS',
          message: 'An account with this email address already exists.'
        }
      });
    }

    const salt = await bcrypt.genSalt(10);
    const passwordHash = await bcrypt.hash(password, salt);
    const userId = `usr_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;
    const profileId = `prf_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;

    // Transaction for atomic user creation
    const createUserTx = db.transaction(() => {
      db.prepare(`
        INSERT INTO users (id, email, password_hash, full_name, role, created_at, updated_at)
        VALUES (?, ?, ?, ?, 'user', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
      `).run(userId, normalizedEmail, passwordHash, fullName.trim());

      db.prepare(`
        INSERT INTO profiles (id, user_id, headline, bio, experience_years, target_role, onboarding_completed, created_at, updated_at)
        VALUES (?, ?, '', '', 0, NULL, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
      `).run(profileId, userId);
    });

    createUserTx();

    const userPayload = { id: userId, email: normalizedEmail, role: 'user' };
    const token = generateToken(userPayload);
    setAuthCookies(res, token);

    AnalyticsService.trackEvent(userId, 'user_signup', { method: 'password' });

    return res.status(201).json({
      user: {
        id: userId,
        email: normalizedEmail,
        fullName: fullName.trim(),
        role: 'user'
      },
      ...((req.headers.origin && req.headers['x-client-platform'] !== 'native') ? {} : { token })
    });
  } catch (err: any) {
    if (err.name === 'ZodError') {
      return res.status(422).json({
        error: {
          code: 'VALIDATION_ERROR',
          message: err.issues.map((e: any) => e.message).join(', ')
        }
      });
    }
    next(err);
  }
});

// POST /api/auth/login
router.post('/login', async (req, res, next) => {
  try {
    const { email, password } = LoginSchema.parse(req.body);
    const db = getDatabase();

    const normalizedEmail = email.toLowerCase().trim();
    const user = db.prepare('SELECT * FROM users WHERE email = ?').get(normalizedEmail) as any;

    const passwordHash = user?.password_hash || DUMMY_PASSWORD_HASH;
    const isMatch = await bcrypt.compare(password, passwordHash);
    if (!user || !isMatch) {
      return res.status(401).json({
        error: {
          code: 'INVALID_CREDENTIALS',
          message: 'Invalid email or password.'
        }
      });
    }

    const userPayload = { id: user.id, email: user.email, role: user.role };
    const token = generateToken(userPayload, Number(user.token_version || 0));
    setAuthCookies(res, token);

    AnalyticsService.trackEvent(user.id, 'user_login', { method: 'password' });

    return res.json({
      user: {
        id: user.id,
        email: user.email,
        fullName: user.full_name,
        role: user.role,
        avatarUrl: user.avatar_url
      },
      ...((req.headers.origin && req.headers['x-client-platform'] !== 'native') ? {} : { token })
    });
  } catch (err: any) {
    if (err.name === 'ZodError') {
      return res.status(422).json({
        error: {
          code: 'VALIDATION_ERROR',
          message: err.issues.map((e: any) => e.message).join(', ')
        }
      });
    }
    next(err);
  }
});

// GET /api/auth/me (Session restoration)
router.get('/me', authenticate, (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const db = getDatabase();

    const user = db.prepare('SELECT id, email, full_name, role, avatar_url, created_at FROM users WHERE id = ?').get(userId) as any;
    if (!user) {
      return res.status(404).json({
        error: {
          code: 'USER_NOT_FOUND',
          message: 'User session not found in database.'
        }
      });
    }

    const profile = db.prepare('SELECT * FROM profiles WHERE user_id = ?').get(userId) as any;

    return res.json({
      user: {
        id: user.id,
        email: user.email,
        fullName: user.full_name,
        role: user.role,
        avatarUrl: user.avatar_url,
        createdAt: user.created_at
      },
      profile: profile || null
    });
  } catch (err) {
    next(err);
  }
});

// POST /api/auth/logout - revoke every token currently issued for this account
router.post('/logout', authenticate, (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const db = getDatabase();
    db.prepare('UPDATE users SET token_version = token_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?')
      .run(req.user!.id);
    clearAuthCookies(res);
    return res.json({ success: true, message: 'Session revoked successfully.' });
  } catch (err) {
    next(err);
  }
});

export default router;
