# Career Hub Completion Tracker

Last updated: 2026-12-09
Repository: https://github.com/kabeesh395-oss/career
Working branch: `maintenance/daily-2026-12-08`
PR #11: https://github.com/kabeesh395-oss/career/pull/11
PR #12: https://github.com/kabeesh395-oss/career/pull/12

A feature is VERIFIED only when its real data path, validation, regression tests and applicable CI pass. A UI control or backend route alone is not completion.

## Product status

| Area | Status | Evidence / remaining work |
|---|---|---|
| Authentication, password hashing, JWT, revocation, tenant isolation | Backend verified | Auth, JWT constraints, revocation, protected routes and cross-user isolation passed backend CI. |
| Browser authentication and CSRF | Backend/client verified; native WebView login regression fixed, CI pending | HttpOnly session cookie; browser JWT omitted from JSON; CSRF required for cookie-authenticated mutations; native Capacitor bearer compatibility. Quality Gates #124 and #131 passed. Verify cross-origin HTTPS behavior on a live deployment. |
| CSP and browser security headers | Config + regression verified | Vercel CSP blocks inline/eval scripts, frames and plugin objects; CSP configuration test passed in #127. Inline styles remain permitted. XSS risk is reduced, not eliminated. |
| Onboarding and profile | Backend verified; ProfilePage UI regression added; #133 pending | Zero-experience and skill provenance regressions pass. Complete frontend onboarding/profile edit and empty/error journeys. |
| Nine readiness pillars | Backend verified | User-scoped evidence coverage for all nine pillars. Full UI presentation and navigation audit pending. |
| Aptitude, communication and job-alignment assessments | Backend verified; AssessmentPage UI test corrected for #133 | Exact q1–q5 IDs enforced; invalid answers rejected with no evidence write. New AssessmentPage UI regression covers all three workflows. |
| Roadmap and Next Best Action | Implemented; RoadmapPage UI regression added for #134 | Regeneration preserves prior roadmaps/tasks. New test covers persisted load, detail expansion, task completion and regenerate-from-gaps; navigation, empty/error and history journeys remain. |
| Skill gap analysis | Backend verified; frontend audit pending | User-specific catalogue gaps and provenance. |
| Learning progress | Backend + UI verified in #131 | Status invariants (0 / 1–99 / 100), timestamp semantics, persistence and LearningPage start/complete/filter test passed. Dedicated sprint planning still needs audit. |
| Mock interviews | Backend + UI verified in #131 | Role/difficulty question selection and deterministic evaluation disclosed; InterviewPage test covers start, answers, feedback and completion. |
| Dashboard analytics | Backend + UI verified in #127/#131; new AnalyticsPage retry and partial-source error states added; DashboardPage distinguishes unavailable data from true zero/no-record states, including activity stream. UI tests added; current CI pending | Readiness derives only from persisted nine-pillar snapshot; no synthetic baseline/activity score. Dashboard null state and task-source regression passed. |
| Resume upload and analysis | Backend verified | Owner scoping, validation and honest heuristic limitations. Not employer ATS ranking. |
| Profile-driven resume builder | Backend + UI verified in #131 | Uses saved profile, education, skills with provenance, user-owned projects and user-entered work history. Default unselected role and legacy starter projects excluded. |
| Work-history CRUD | Backend + UI verified in #131 | Migration 005, owner-scoped add/edit/delete, YYYY-MM validation, current-role/end-date rules, profile/builder persistence and UI add journey passed. Entries are user-reported, not independently verified. |
| Resume DOCX/PDF export | Backend + UI verified in #131 | Valid OpenXML DOCX; browser print-to-PDF preserves Unicode via native print dialog. Uploaded and profile-driven resume paths are owner-scoped and tested. PDF is browser print flow, not a server-generated PDF binary. |
| Android resume export | Implemented; Android unit tests passed in #137–#139 | Added Resume Builder tab with native PdfDocument PDF and OpenXML DOCX via Storage Access Framework; exporter and source-provenance unit tests added. Physical device save flow remains unverified. |
| Gemini request reliability | Server mocked behavior verified; authenticated live-probe endpoint/UI added; Android BuildConfig key path removed; user key masked and encrypted with Android Keystore; live deployment connectivity and device encryption test remain unverified | gemini-2.5-flash default; placeholder key rejection; bounded 429/5xx retries; key in x-goog-api-key header; schema validation and deterministic fallback. Live Google connectivity not verified. |
| Opportunity catalog | Disclosure verified | Static match scores and unverified ROI claims removed; dates/fees/prizes/eligibility disclosed as not live-verified. |
| Dependencies and backend reliability | Verified in #131 | Zod 4.6.7, Multer 2.5.0, dependency audit/lockfile remediation and backend test suites passed. |
| Responsive UI, accessibility and navigation | Pending audit | Route-by-route mobile/tablet/desktop, keyboard, screen-reader and broken-link testing remains. |
| Production deployment | Blocked / not verified | Vercel status checks return project build-rate-limit upgrade prompt. No paid plan change authorized; no deployment claimed. |
| Physical Android device verification | Not run | CI unit tests pass; physical device journey not verified. |

## Latest CI evidence

- Quality Gate #114: all six jobs passed for dashboard analytics provenance and learning progress contract changes.
- Quality Gates #123, #124, #125, #126, #127 and #128: all six jobs passed on their respective commits. #124 included browser cookie/CSRF and native WebView bearer compatibility; #127 included dashboard, resume upload export and CSP tests.
- Quality Gate #131: all six jobs passed on commit `189e24ad92e382cdcdbcebce3e09ae07485664e0`, including backend, client, Android Gradle, secret scanner, repository inspection and dependency remediation. It covers work-history CRUD, profile-driven resume exports, LearningPage and InterviewPage journeys.
- Quality Gates #129 and #130 failed on stale test expectations after source-label/work-history changes. The assertions were corrected; #131 passed.
- Quality Gate #132 failed only the client TypeScript build due to an unused test callback parameter; removed the unused parameter. Quality Gate #133 reruns AssessmentPage coverage and adds ProfilePage preset/persistence coverage. Quality Gate #134 will add RoadmapPage UI journey coverage.

## Current execution boundaries

- PR #11 and PR #12 remain open and unmerged; `main` remains unchanged.
- Browser cookie/CSRF behavior is backend-tested but still needs live cross-origin HTTPS validation.
- Gemini retry plumbing is mocked-tested; live provider connectivity and credential presence are unverified. Do not retrieve or expose secrets.
- Vercel preview checks currently fail due to build-rate-limit. Do not upgrade or spend money.
- AnalyticsPage has retryable API errors and labels recent activity as events rather than audit events. Dashboard partial-source failures are surfaced and unavailable analytics no longer appear as zero values; regression tests added. Edge AI status no longer asserts zero data leakage or GDPR certification without an audit, removes unsubstantiated local-only privacy guarantees, and discloses that some user text is sent to configured Gemini cloud services. UI displays the notice; regression test added. No production deployment, physical-device test or production-readiness claim.

## Resume procedure

1. Re-fetch PR #11/#12, current branch head, `main` head and CI runs.
2. Read this file and `CAREER_HUB_MASTER_COMPLETION.md`.
3. Verify Quality Gate #132; fix failures and rerun.
4. Continue from the remaining critical UI/security/deployment items; do not repeat passed work.
5. Update this tracker and master record after each meaningful implementation.
6. Do not merge without explicit approval.
