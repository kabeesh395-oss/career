import rateLimit from 'express-rate-limit';
import dotenv from 'dotenv';

dotenv.config();

const MAX_CONFIGURED_LIMIT = 100_000;

export function readPositiveLimit(value: string | undefined, fallback: number): number {
  const normalized = value?.trim() || '';
  if (!/^\d+$/.test(normalized)) return fallback;
  const parsed = Number(normalized);
  return Number.isSafeInteger(parsed) && parsed > 0 && parsed <= MAX_CONFIGURED_LIMIT
    ? parsed
    : fallback;
}

export const rateLimitSettings = Object.freeze({
  api: readPositiveLimit(process.env.RATE_LIMIT_MAX, 100),
  ai: readPositiveLimit(process.env.AI_RATE_LIMIT_MAX, 10),
  authentication: readPositiveLimit(process.env.AUTH_RATE_LIMIT_MAX, 20)
});

// Standard API Rate Limiter (configurable requests / minute)
export const apiLimiter = rateLimit({
  windowMs: 60 * 1000,
  max: rateLimitSettings.api,
  standardHeaders: true,
  legacyHeaders: false,
  message: {
    error: 'Too many requests from this IP, please try again after 60 seconds.',
    statusCode: 429
  }
});

// Strict Rate Limiter for Expensive AI & Upload Endpoints (configurable requests / minute)
export const expensiveAiLimiter = rateLimit({
  windowMs: 60 * 1000,
  max: rateLimitSettings.ai,
  standardHeaders: true,
  legacyHeaders: false,
  message: {
    error: 'AI generation limit reached. Please wait 60 seconds before submitting another request.',
    statusCode: 429
  }
});

// Authentication endpoints are intentionally stricter than general API traffic.
export const authLimiter = rateLimit({
  windowMs: 15 * 60 * 1000,
  max: rateLimitSettings.authentication,
  standardHeaders: true,
  legacyHeaders: false,
  message: {
    error: 'Too many authentication attempts. Please try again later.',
    statusCode: 429
  }
});
