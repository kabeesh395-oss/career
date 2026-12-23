import dotenv from 'dotenv';

dotenv.config();

export interface AppConfig {
  env: 'development' | 'staging' | 'production';
  port: number;
  jwtSecret: string;
  geminiApiKey: string;
  databasePath: string;
  corsOrigin: string;
  rateLimitMax: number;
  aiRateLimitMax: number;
  trustProxyHops: number;
}

export function parseTrustProxyHops(value: string | undefined, env: string | undefined): number {
  const normalized = value?.trim() || '';
  if (!normalized) {
    if (env === 'production') {
      throw new Error('[FATAL] TRUST_PROXY_HOPS must be explicitly configured in production (use 0 for direct connections).');
    }
    return 0;
  }
  if (!/^\d+$/.test(normalized)) {
    throw new Error('TRUST_PROXY_HOPS must be a whole number between 0 and 5.');
  }
  const parsed = Number(normalized);
  if (!Number.isSafeInteger(parsed) || parsed < 0 || parsed > 5) {
    throw new Error('TRUST_PROXY_HOPS must be a whole number between 0 and 5.');
  }
  return parsed;
}

function loadConfig(): AppConfig {
  const env = (process.env.NODE_ENV as AppConfig['env']) || 'development';
  const isProd = env === 'production';

  const jwtSecret = process.env.JWT_SECRET?.trim() || '';
  // Legacy config field is retained for compatibility; Gemini is disabled.
  const geminiApiKey = '';
  const trustProxyHops = parseTrustProxyHops(process.env.TRUST_PROXY_HOPS, env);

  // Fail fast in production if critical secrets are missing
  if (isProd && !jwtSecret) {
    throw new Error('[FATAL] JWT_SECRET must be defined in production environment variables.');
  }

  return {
    env,
    port: parseInt(process.env.PORT || '5000', 10),
    jwtSecret,
    geminiApiKey,
    databasePath: process.env.DATABASE_PATH || './careerpilot.db',
    corsOrigin: process.env.CORS_ORIGIN || '*',
    rateLimitMax: parseInt(process.env.RATE_LIMIT_MAX || '100', 10),
    aiRateLimitMax: parseInt(process.env.AI_RATE_LIMIT_MAX || '10', 10),
    trustProxyHops
  };
}

export const config = loadConfig();
