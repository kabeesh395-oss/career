# Career Hub — Current Architecture

This document describes the implementation present in the repository. It deliberately separates implemented behavior from integrations that remain unverified or unavailable. It is not a claim that production deployment, physical-device validation, or every external integration has passed.

## 1. Runtime components

| Component | Technology | Responsibility |
|---|---|---|
| Web client | React 18, TypeScript, Vite | Browser UI, forms, dashboard, resume workflows, assessments and interview journeys |
| Android client | Kotlin, Jetpack Compose, Room, Retrofit/OkHttp | Native UI, local persistence, profile and learning workflows, optional Gemini calls |
| API | Node.js, Express, TypeScript | Authentication, user-scoped APIs, analytics, assessments, resume processing, roadmap and interview endpoints |
| Server database | SQLite, WAL mode, foreign keys | Persistent account and career records |
| Android database | Room / SQLite | Device-side application data and account-scoped learning/practice state |
| AI services | Google Gemini API plus deterministic application logic | Optional text generation/analysis where a real provider call is implemented; deterministic fallbacks where disclosed |

The web client normally calls the same-origin `/api` path. A configured `VITE_API_URL` or user-selected API URL can point to a separate backend. The Android emulator uses its configured local-development API URL unless an API URL is supplied.

## 2. Authentication and browser security

- Passwords are hashed with bcrypt before storage.
- Server-issued JWTs use HS256, issuer and audience validation, a seven-day expiry, and a database-backed token-version check for revocation.
- Browser sessions use an HttpOnly `cp_session` cookie. Mutating cookie-authenticated requests require the matching `cp_csrf` cookie and `X-CSRF-Token` header.
- Browser requests use credentialed CORS. Production requires an explicit `CORS_ORIGIN` allowlist; wildcard credentialed CORS is rejected.
- Native WebView requests identify themselves with `X-Client-Platform: native` and use bearer tokens. Browser-origin responses do not expose bearer JWTs.
- Browser logout clears local UI state immediately. If the server cannot be reached, a local logout intent is retained and retried on the next restoration; a later successful login clears any stale intent.
- Express uses Helmet, request validation, global/auth/expensive-operation rate limits and centralized error handling.

The deployed Vercel CSP currently allows HTTPS connections broadly through `connect-src https:` because the production API origin has not been established from repository configuration. This is a known residual hardening item; narrowing it without confirming the deployed API origin could break production requests. Cross-origin production cookie behavior still requires live deployment verification.

## 3. Data ownership and persistence

- Server APIs authenticate the caller and use the authenticated user ID in data reads and mutations. Resume records, work history, projects, assessments, interviews and analytics are owner-scoped in their relevant routes and queries.
- SQLite uses WAL mode and foreign-key enforcement. User creation and other critical multi-row changes use transactions.
- Android Room stores local data. Several learning, sprint, coding-challenge and opportunity-progress tables are scoped by account after the Room 6→7 migration.
- Historical Android rows whose owner cannot be reconstructed are retained under `legacy_user`; they are not reassigned to an arbitrary account.
- Activity events are informational telemetry. They are not a security audit log.

Do not describe the product as zero-cloud, zero-data-leakage, or GDPR-certified. When a Gemini-backed feature is used, the relevant prompt and user-supplied text may be transmitted to Google according to the configured integration.

## 4. AI and model boundaries

### Server-side Gemini

- The server reads `GEMINI_API_KEY` from its runtime environment; the key is not returned to the client.
- `GEMINI_MODEL` selects the model; the default is `gemini-2.5-flash`.
- Requests send the key in the `x-goog-api-key` header, use a bounded timeout, and retry transient HTTP 429/5xx responses.
- The authenticated `POST /api/edge-ai/verify` endpoint makes a minimal non-personal probe and returns configuration/reachability/model/latency metadata, never the key.
- Gemini is used only in code paths that explicitly call the provider. Other paths use deterministic role matrices, parsers or heuristics. A configured key alone does not mean every feature is AI-powered.

### Android Gemini

- The Android client does not bundle a provider key in the APK.
- Users can supply their own Gemini key in Integrations. The settings workflow encrypts the stored value with Android Keystore and migrates legacy plaintext preferences; the client keeps the active key in memory.
- Requests use the `x-goog-api-key` header, disable HTTP request logging, and retry transient 429/5xx responses.
- When these features run, the prompt is sent to Google's Gemini service. The app does not claim that this processing is on-device or private from the provider.

### Local inference status

`LocalInferenceProvider` is an integration boundary for a future ONNX/QNN runtime. It reports unavailable until model weights and a runtime are actually mounted. Snapdragon/QNN hardware validation remains pending; no simulated NPU metrics or benchmark claims are supported.

### Interview evaluation

- The web mock-interview flow currently uses a deterministic practice indicator based on generic technical-keyword presence and answer length. It is not a live AI evaluation, expert grade, or assessment of correctness/clarity. The UI and analytics label it as a practice indicator.
- The Android structured interview path uses a deterministic indicator based on question-keyword coverage and answer length; it does not generate separate technical-depth or communication-clarity subscores. The Android conversational path attempts Gemini when a user key is configured and uses a disclosed deterministic fallback otherwise. Both are practice aids, not verified qualifications.

## 5. Resume and career workflows

- The profile-driven resume builder uses saved profile fields, skills, projects and (on the web backend) user-entered work history. Missing employment details and achievements are not invented.
- The web backend generates DOCX as an OpenXML package. Web PDF output uses the browser print dialog; it is not a server-generated PDF binary.
- Android generates PDF using `PdfDocument` and DOCX using an OpenXML ZIP package, saved through the Storage Access Framework.
- Resume upload and text extraction are owner-scoped. ATS analysis may use Gemini when configured; deterministic fallback behavior must be labeled as such.
- Dashboard metrics are calculated from saved career records and persisted readiness snapshots. Missing or unavailable analytics must not be represented as zero-valued evidence.

## 6. External integrations and explicit limitations

- Job matching compares user-provided job descriptions with saved profile/skill evidence. It is not a live job-board feed unless a separate source is explicitly connected.
- Peer matchmaking and calendar booking are unavailable. The UI disables booking rather than claiming that a peer session or calendar invite was created.
- Salary scenarios use user-entered values. The application does not claim live market salary benchmarks or percentile data.
- Local Snapdragon/QNN inference is unavailable pending actual runtime and device validation.
- Real Gemini reachability, cross-origin production cookie behavior, physical Android Keystore/file-save flows, and production deployment require environment/device access and have not been inferred from unit tests or preview checks.

## 7. Quality and deployment

The repository's GitHub Actions quality gate includes secret scanning, backend compilation and tests, Android unit tests, client build/tests, repository inspection and compatible dependency remediation. A queued or pending run is not a passing run. Vercel preview readiness is not production verification; build-rate-limit failures must not be described as successful deployment.

Use the repository completion trackers for the latest commit-level recovery state and verification evidence.
