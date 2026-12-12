import { Request, Response, NextFunction } from 'express';
import jwt from 'jsonwebtoken';
import crypto from 'crypto';
import { getDatabase } from '../db/database.js';

let ephemeralDevSecret: string | null = null;
const JWT_ISSUER = 'career-hub-api';
const JWT_AUDIENCE = 'career-hub-client';

export function getJwtSecret(): string {
  const secret = process.env.JWT_SECRET?.trim();
  if (secret && secret.length >= 32) {
    return secret;
  }

  if (process.env.NODE_ENV === 'production') {
    throw new Error('FATAL: JWT_SECRET environment variable is missing or insecure in production. Minimum 32 characters required.');
  }

  // Development/Test ephemeral random key generated once per server instance (never hardcoded, never predictable)
  if (!ephemeralDevSecret) {
    ephemeralDevSecret = crypto.randomBytes(32).toString('hex');
  }
  return ephemeralDevSecret;
}

export function validateAuthConfig(): void {
  if (process.env.NODE_ENV === 'production') {
    const secret = process.env.JWT_SECRET?.trim();
    if (!secret || secret.length < 32) {
      console.error('[FATAL CONFIG ERROR] JWT_SECRET must be set with at least 32 characters in production.');
      process.exit(1);
    }
  }
}

export interface AuthenticatedUser {
  id: string;
  email: string;
  role: string;
}

export interface AuthenticatedRequest extends Request {
  user?: AuthenticatedUser;
}

export function generateToken(user: AuthenticatedUser, tokenVersion = 0): string {
  return jwt.sign(
    { id: user.id, email: user.email, role: user.role, ver: tokenVersion },
    getJwtSecret(),
    { expiresIn: '7d', algorithm: 'HS256', issuer: JWT_ISSUER, audience: JWT_AUDIENCE }
  );
}

function readCookie(req: Request, name: string): string | null {
  const header = req.headers.cookie;
  if (!header) return null;
  for (const part of header.split(';')) {
    const separator = part.indexOf('=');
    if (separator < 0 || part.slice(0, separator).trim() !== name) continue;
    try { return decodeURIComponent(part.slice(separator + 1).trim()); }
    catch { return null; }
  }
  return null;
}

function cookieSameSite(): 'Lax' | 'Strict' | 'None' {
  const setting = process.env.AUTH_COOKIE_SAME_SITE?.toLowerCase();
  if (setting === 'strict') return 'Strict';
  if (setting === 'none') return 'None';
  if (setting === 'lax') return 'Lax';
  return process.env.NODE_ENV === 'production' ? 'None' : 'Lax';
}

export function setAuthCookies(res: Response, token: string): void {
  const sameSite = cookieSameSite();
  const secure = process.env.NODE_ENV === 'production' || sameSite === 'None';
  const sessionAttributes = `Path=/api; Max-Age=604800; SameSite=${sameSite}${secure ? '; Secure' : ''}`;
  const csrfAttributes = `Path=/; Max-Age=604800; SameSite=${sameSite}${secure ? '; Secure' : ''}`;
  const csrfToken = crypto.randomBytes(32).toString('hex');
  res.setHeader('Set-Cookie', [
    `cp_session=${encodeURIComponent(token)}; ${sessionAttributes}; HttpOnly`,
    `cp_csrf=${encodeURIComponent(csrfToken)}; ${csrfAttributes}`
  ]);
  res.setHeader('X-CSRF-Token', csrfToken);
}

export function clearAuthCookies(res: Response): void {
  const sameSite = cookieSameSite();
  const secure = process.env.NODE_ENV === 'production' || sameSite === 'None';
  const sessionAttributes = `Path=/api; Max-Age=0; SameSite=${sameSite}${secure ? '; Secure' : ''}`;
  const csrfAttributes = `Path=/; Max-Age=0; SameSite=${sameSite}${secure ? '; Secure' : ''}`;
  res.setHeader('Set-Cookie', [
    `cp_session=; ${sessionAttributes}; HttpOnly`,
    `cp_csrf=; ${csrfAttributes}`
  ]);
}

export function authenticate(req: AuthenticatedRequest, res: Response, next: NextFunction) {
  const authHeader = req.headers.authorization;
  const bearerToken = authHeader?.startsWith('Bearer ') ? authHeader.slice(7).trim() : '';
  const cookieToken = readCookie(req, 'cp_session');
  const usingCookie = !bearerToken && Boolean(cookieToken);
  const token = bearerToken || cookieToken || '';

  if (!token) {
    return res.status(401).json({
      error: {
        code: 'UNAUTHORIZED',
        message: 'Authentication required. Please provide a valid Bearer token.'
      }
    });
  }

  if (usingCookie) {
    const csrfCookie = readCookie(req, 'cp_csrf');
    if (csrfCookie) res.setHeader('X-CSRF-Token', csrfCookie);
  }
  if (usingCookie && !['GET', 'HEAD', 'OPTIONS'].includes(req.method.toUpperCase())) {
    const csrfCookie = readCookie(req, 'cp_csrf');
    const csrfHeader = req.headers['x-csrf-token'];
    const supplied = typeof csrfHeader === 'string' ? csrfHeader : '';
    const valid = Boolean(csrfCookie && supplied && csrfCookie.length === supplied.length
      && crypto.timingSafeEqual(Buffer.from(csrfCookie), Buffer.from(supplied)));
    if (!valid) {
      return res.status(403).json({
        error: { code: 'CSRF_VALIDATION_FAILED', message: 'A valid CSRF token is required for this browser request.' }
      });
    }
  }

  try {
    const decoded = jwt.verify(token, getJwtSecret(), {
      algorithms: ['HS256'],
      issuer: JWT_ISSUER,
      audience: JWT_AUDIENCE
    }) as AuthenticatedUser;
    if (!decoded || typeof decoded.id !== 'string' || typeof decoded.email !== 'string' || typeof decoded.role !== 'string') {
      return res.status(401).json({
        error: {
          code: 'INVALID_TOKEN',
          message: 'Malformed or invalid authentication token.'
        }
      });
    }

    const currentUser = getDatabase().prepare('SELECT id, email, role, token_version FROM users WHERE id = ?').get(decoded.id) as {
      id: string;
      email: string;
      role: string;
      token_version?: number;
    } | undefined;
    const tokenVersion = Number((decoded as AuthenticatedUser & { ver?: number }).ver ?? 0);
    if (!currentUser || tokenVersion !== Number(currentUser.token_version ?? 0)) {
      if (usingCookie) clearAuthCookies(res);
      return res.status(401).json({
        error: {
          code: 'SESSION_REVOKED',
          message: 'Your session is no longer valid. Please log in again.'
        }
      });
    }

    req.user = {
      id: decoded.id,
      email: currentUser.email,
      role: currentUser.role
    };

    next();
  } catch (err: any) {
    if (err.name === 'TokenExpiredError') {
      if (usingCookie) clearAuthCookies(res);
      return res.status(401).json({
        error: {
          code: 'TOKEN_EXPIRED',
          message: 'Your session has expired. Please log in again.'
        }
      });
    }

    if (usingCookie) clearAuthCookies(res);
    return res.status(401).json({
      error: {
        code: 'INVALID_TOKEN',
        message: 'Invalid authentication credentials.'
      }
    });
  }
}
