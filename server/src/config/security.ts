import helmet from 'helmet';

/**
 * API security headers. The browser application has its own deployment-level CSP
 * in client/vercel.json; this middleware also protects any HTML or error surface
 * served by the API host and consistently applies anti-framing/resource policies.
 */
export function createSecurityHeaders() {
  return helmet({
    contentSecurityPolicy: {
      directives: {
        defaultSrc: ["'self'"],
        baseUri: ["'self'"],
        objectSrc: ["'none'"],
        frameAncestors: ["'none'"],
        formAction: ["'self'"],
        scriptSrc: ["'self'"],
        scriptSrcAttr: ["'none'"],
        styleSrc: ["'self'", "'unsafe-inline'"],
        imgSrc: ["'self'", 'data:', 'blob:', 'https:'],
        fontSrc: ["'self'", 'data:', 'https:'],
        connectSrc: ["'self'", 'https:'],
        frameSrc: ["'none'"]
      }
    },
    crossOriginEmbedderPolicy: false
  });
}
