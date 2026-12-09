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
| Browser authentication and CSRF | Backend/client verified; native WebView login fix added | HttpOnly session cookie; browser JWT omitted from JSON; CSRF required for cookie-authenticated mutations. Native WebView login now returns bearer token when Origin + `X-Client-Platform: native` are present; `/auth/me` restoration regression added. Backend passed in #143; latest full CI #148 pending. Verify cross-origin HTTPS behavior on a live deployment. |
| CSP and browser security headers | Config + regression verified | Vercel CSP blocks inline/eval scripts, frames and plugin objects; CSP configuration test passed in #127. Inline styles remain permitted. XSS risk is reduced, not eliminated. |
| Onboarding and profile | Backend verified; ProfilePage UI regression included in current CI | Zero-experience and skill provenance regressions pass. Complete frontend onboarding/profile edit and empty/error journeys. |
| Nine readiness pillars | Backend verified | User-scoped evidence coverage for all nine pillars. Full UI presentation and navigation audit pending. |
| Aptitude, communication and job-alignment assessments | Backend verified; AssessmentPage UI journey tests included in current CI | Exact q1–q5 IDs enforced; invalid answers rejected with no evidence write. New AssessmentPage UI regression covers all three workflows. |
| Roadmap and Next Best Action | Implemented; RoadmapPage UI journey tests included in current CI | Regeneration preserves prior roadmaps/tasks. New test covers persisted load, detail expansion, task completion and regenerate-from-gaps; navigation, empty/error and history journeys remain. |
| Skill gap analysis | Backend verified; frontend audit pending | User-specific catalogue gaps and provenance. |
| Learning progress | Backend + UI verified in #131 | Status invariants (0 / 1–99 / 100), timestamp semantics, persistence and LearningPage start/complete/filter test passed. Android Skill Sprints currently use two seeded practice templates. Milestones persist locally; completion is self-reported, cannot be claimed until every milestone is completed, and is not a GitHub-verified credential or XP award. Dynamic/personalized sprint creation remains incomplete. |
| Skill sprints | Milestone tracking hardened; current CI pending | Sequential milestone progression prevents skipping; claimed sprints cannot be edited; completion requires all milestones and is explicitly self-reported. Removed false GitHub credential and XP claims. Tests cover claim eligibility and sequential progress. Templates are static; personalized sprint generation remains incomplete. |
| Mock interviews | Backend + UI verified in #131; Android copy corrected | Role/difficulty question selection and deterministic evaluation disclosed; Android UI no longer claims every session is live AI. Gemini assistance is attempted when configured; deterministic fallback is used when unavailable. |
| Dashboard analytics | Backend + UI verified in #127/#131; new AnalyticsPage retry and DashboardPage partial-source failure states added. Missing data is no longer displayed as zero or as an empty activity stream. UI tests included in current CI | Readiness derives only from persisted nine-pillar snapshot; no synthetic baseline/activity score. Dashboard null state and task-source regression passed. |
| Resume upload and analysis | Backend verified | Owner scoping, validation and heuristic limitations. ATS estimate is not an employer ATS ranking or technical competency verification. |
| Resume bullet rewriting | Fact-preserving fallback hardened; CI pending | Offline rewrite no longer fabricates metrics, tools, uptime, scale or impact scores. Gemini output is rejected for new numeric claims, common unsupported tools and ungrounded achievement verbs. UI labels missing impact as not assigned. Unit tests added for offline no-metric, preserved-metric and blank-input cases. |
| Job description matching | Heuristic matching with explicit sample disclosure; CI pending | Preset company descriptions are labeled SAMPLE JD, not live vacancies. Custom JD input is supported. Fit estimate is keyword/profile alignment, not employer ATS scoring. Custom JD input is supported. |
| Profile-driven resume builder | Backend + UI verified in #131 | Uses saved profile, education, skills with provenance, user-owned projects and user-entered work history. Default unselected role and legacy starter projects excluded. |
| Work-history CRUD | Backend + UI verified in #131 | Migration 005, owner-scoped add/edit/delete, YYYY-MM validation, current-role/end-date rules, profile/builder persistence and UI add journey passed. Entries are user-reported, not independently verified. |
| Resume DOCX/PDF export | Backend + UI verified in #131 | Valid OpenXML DOCX; browser print-to-PDF preserves Unicode via native print dialog. Uploaded and profile-driven resume paths are owner-scoped and tested. PDF is browser print flow, not a server-generated PDF binary. |
| Android resume export | Implemented; exporter unit tests passed in #137–#139 | Added Resume Builder tab with native PdfDocument PDF and OpenXML DOCX via Storage Access Framework; exporter and source-provenance unit tests added. Physical device save flow remains unverified. |
| Gemini request reliability | Authenticated server-side live-probe endpoint/UI added; Android BuildConfig key path removed; user key masked and AES-GCM encrypted with Android Keystore. Exact-head CI #148 pending; real deployment connectivity and device encryption test remain unverified | gemini-2.5-flash default; placeholder key rejection; bounded 429/5xx retries; key in x-goog-api-key header; schema validation and deterministic fallback. Live Google connectivity not verified. |
| Opportunity catalog | Disclosure verified | Static match scores and unverified ROI claims removed; dates/fees/prizes/eligibility disclosed as not live-verified. |
| Dependencies and backend reliability | Verified in #131 | Zod 4.6.7, Multer 2.5.0, dependency audit/lockfile remediation and backend test suites passed. |
| Responsive UI, accessibility and navigation | Pending audit | Route-by-route mobile/tablet/desktop, keyboard, screen-reader and broken-link testing remains. |
| Production deployment | Blocked / not verified | Vercel status checks return project build-rate-limit upgrade prompt. No paid plan change authorized; no deployment claimed. |
| Physical Android device verification | Not run | CI unit tests pass; physical device journey not verified. |

## Latest CI evidence

- Current exact branch head: `5d326b1b6660b65333a1e7c15e4862f3dff8cffc` (PR #11). Quality Gate #148: secret scanner and backend verification passed; Android Gradle and client build/tests were still in progress at the last check. Do not treat this as a complete green gate.
- Quality Gates #137–#145: Android Gradle tests passed on several successive commits, including resume export, grounded outreach and Gemini header transport; backend and secret scanner passed on recent runs. Client build/test jobs had not yet completed in the latest observed runs.
- Quality Gate #114: all six jobs passed for dashboard analytics provenance and learning progress contract changes.
- Quality Gates #123, #124, #125, #126, #127 and #128: all six jobs passed on their respective commits. #124 included browser cookie/CSRF and native WebView bearer compatibility; #127 included dashboard, resume upload export and CSP tests.
- Quality Gate #131: all six jobs passed on commit `189e24ad92e382cdcdbcebce3e09ae07485664e0`, including backend, client, Android Gradle, secret scanner, repository inspection and dependency remediation. It covers work-history CRUD, profile-driven resume exports, LearningPage and InterviewPage journeys.
- Quality Gates #129 and #130 failed on stale test expectations after source-label/work-history changes. The assertions were corrected; #131 passed. Earlier #132 failed on an unused test callback parameter; corrected in subsequent commits. #136 failed on a case-sensitive resume-name assertion; corrected in #137 and Android tests passed on that and subsequent commits.

## Current execution boundaries

- PR #11 and PR #12 remain open and unmerged; `main` remains unchanged.
- Browser cookie/CSRF behavior is backend-tested but still needs live cross-origin HTTPS validation.
- Gemini retry and probe behavior are mocked-tested. Authenticated `/edge-ai/verify` now makes a minimal non-personal provider request and never returns the key; real deployed connectivity remains unverified. Android no longer embeds a BuildConfig key; user-supplied keys are encrypted at rest. Do not retrieve or expose secrets.
- Vercel preview checks currently fail due to build-rate-limit. Do not upgrade or spend money.
- AnalyticsPage has retryable API errors and labels recent activity as events rather than audit events. Dashboard partial-source failures are surfaced and unavailable analytics no longer appear as zero values; regression tests added. Edge AI status no longer asserts zero data leakage or GDPR certification without an audit, removes unsubstantiated local-only privacy guarantees, and discloses that some user text is sent to configured Gemini cloud services. UI displays the notice; regression test added. Skill Sprint UI now has an honest empty state and explicit self-reported completion disclosure. Interview UI no longer advertises deterministic fallback sessions as live AI. Resume bullet rewriting no longer fabricates metrics or impact scores; sample job descriptions and heuristic fit scores are explicitly disclosed. Resume bullet rewrite UI now shows impact as unassigned rather than fabricating a percentage. Preset job descriptions and ATS heuristics have explicit disclosures. No production deployment, physical-device test or production-readiness claim.

## Resume procedure

1. Re-fetch PR #11/#12, current branch head, `main` head and CI runs.
2. Read this file and `CAREER_HUB_MASTER_COMPLETION.md`.
3. Verify Quality Gate #148 and subsequent exact-head runs; fix failures and rerun.
4. Continue from the remaining critical UI/security/deployment items; do not repeat passed work.
5. Update this tracker and master record after each meaningful implementation.
6. Do not merge without explicit approval.
