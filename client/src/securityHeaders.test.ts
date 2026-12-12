import { describe, expect, it } from 'vitest';
import vercelConfig from '../vercel.json';

describe('production browser security headers', () => {
  it('applies a restrictive CSP and anti-framing/content-sniffing headers to every route', () => {
    const rule = vercelConfig.headers.find((entry: { source: string }) => entry.source === '/(.*)');
    expect(rule).toBeDefined();
    const headers = new Map<string, string>(rule!.headers.map((header: { key: string; value: string }) => [header.key.toLowerCase(), header.value] as const));
    const csp = headers.get('content-security-policy') as string;

    expect(csp).toContain("default-src 'self'");
    const scriptDirective = csp.split(';').map(value => value.trim()).find(value => value.startsWith('script-src'));
    expect(scriptDirective).toBe("script-src 'self'");
    expect(csp).not.toContain('unsafe-eval');
    expect(csp).toContain("object-src 'none'");
    expect(csp).toContain("frame-ancestors 'none'");
    expect(csp).toContain("style-src 'self' 'unsafe-inline' https://fonts.googleapis.com");
    expect(csp).toContain("font-src 'self' data: https://fonts.gstatic.com");
    expect(csp).toContain("script-src-attr 'none'");
    expect(csp).toContain("frame-src 'none'");
    expect(headers.get('x-content-type-options')).toBe('nosniff');
    expect(headers.get('x-frame-options')).toBe('DENY');
    expect(headers.get('referrer-policy')).toBe('strict-origin-when-cross-origin');
  });
});
