# Privacy and Data Handling

This document describes the repository's current implementation. It is not a GDPR certification, legal opinion, security audit, or promise that every deployment has identical controls.

## 1. Where data is processed and stored

### Web application

- The React web client sends authenticated requests to the Express API.
- The backend stores account and career records in SQLite, including profile data, skills, roadmaps, projects, learning progress, interview practice, assessment evidence, analytics events, and resume metadata.
- Resume uploads are parsed by the backend. Extracted resume text and file metadata are stored server-side; uploaded files are kept in the backend's configured resume-upload directory.
- User-owned records are queried using the authenticated user ID. Canonical catalogs and other non-user-owned reference data may be shared across accounts; do not interpret this as every database table having a `user_id` column.

### Android application

- Career Hub uses a local Room database for app records.
- Firebase Authentication and Firestore synchronization are optional integrations and depend on valid project configuration and user sign-in. Local storage does not mean data is never synchronized to a remote service.
- A user-supplied Gemini API key is encrypted at rest using Android Keystore-backed AES-GCM. The key is not intended to be embedded in the APK.

## 2. External AI and network data flows

- Some career features send user-provided text or prompts to the configured Gemini cloud service. Depending on the feature, this can include resume text, job descriptions, career goals, or interview-practice content.
- Gemini requests use the provider API key in the `x-goog-api-key` request header. The application disables HTTP request logging for the Android Gemini client and does not intentionally log the key.
- Deterministic role/skill comparisons, keyword-overlap job-description matching, and practice indicators are not proof of on-device NPU inference.
- Qualcomm Hexagon NPU inference, audio interview evaluation, and a complete local PII-sanitization pipeline are not implemented or validated in this repository.
- Review the configured provider's data-handling terms before submitting sensitive information. Do not submit confidential employer, customer, or third-party data unless you are authorized to do so.

## 3. Authentication and security controls

- Browser authentication uses an HttpOnly `cp_session` cookie and a separate CSRF token for cookie-authenticated state-changing requests. Browser responses do not expose the session JWT in JSON.
- Native/Capacitor authentication uses a bearer token because the native client must attach it to API requests. Protect the device and its local application storage.
- Production deployments must configure a strong `JWT_SECRET` and an explicit `CORS_ORIGIN` allowlist. Cookies require HTTPS when configured with `SameSite=None`.
- The web deployment and API apply Content Security Policy and other security headers. Inline styles remain allowed by the current UI; CSP reduces some script-injection risks but does not eliminate XSS.
- Rate limits are configured in the API process. Their effectiveness across multiple server instances depends on deployment topology and is not a distributed rate-limit guarantee.

## 4. Account deletion

- Account deletion is available through the Profile page and `DELETE /api/user/delete`. The API requires the current password; the UI also asks for explicit confirmation.
- The API validates stored resume paths and attempts to remove resume files before deleting account records in a SQLite transaction. Missing files are treated as already removed, so a retry can continue.
- If a file cannot be removed, the API returns `DELETION_FAILED` and preserves account/database records so cleanup can be retried.
- Filesystem operations and SQLite transactions cannot form one atomic transaction. A database failure after file removal can leave account records present while a resume file has already been removed.
- Deletion behavior for external provider data, backups, logs, or third-party systems is governed by those systems and deployment policies; this API does not claim to erase those copies.

## 5. Scoring and evidence limitations

- Readiness summaries use persisted evidence snapshots and may show unassessed pillars when qualifying evidence is absent.
- Resume and job-description indicators use deterministic heuristics or configured catalog matching; they are not employer ATS decisions.
- Mock-interview and communication indicators are practice aids. They do not establish correctness, fluency, job readiness, professional credentials, or independently verified skills.
- Self-reported profile, work-history, skill, and project information is not independently verified unless the UI explicitly identifies a supported verification source.

## 6. Operational limitations

- Browser features require the backend API. Gemini features and optional Firebase/Firestore synchronization require network access and valid configuration.
- Some Android records can be used locally, but this does not make the entire product fully offline.
- Data retention, backups, hosting-region selection, encryption at rest for server-side storage, incident response, and provider contractual terms depend on deployment configuration. This repository alone does not establish those operational controls.
- Do not describe Career Hub as zero-cloud, GDPR-certified, or fully on-device. Verify the deployed environment and applicable legal requirements before making privacy or compliance claims.
