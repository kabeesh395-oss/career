# Career Hub Completion Tracker

Last updated: 2026-12-09
Repository: kabeesh395-oss/career
Working branch: maintenance/daily-2026-12-08 (isolated PR branch; `main` remains unchanged)
Active PR: https://github.com/kabeesh395-oss/career/pull/11
Related account-deletion PR: https://github.com/kabeesh395-oss/career/pull/12

A task is VERIFIED only when the relevant implementation, persisted data path, validation, regression tests, and applicable build/checks have passed. UI presence alone is not evidence.

## Completion checklist

| Task | Priority | Status | Evidence / remaining work |
|---|---:|---|---|
| Aptitude answer-ID validation | P0 | Verified | Exactly q1–q5 required; missing, extra, arbitrary and non-string answers rejected; schema and authenticated API regressions passed in Quality Gate #86 |
| Assessment API and persistence | P0 | Verified | Authenticated questions endpoint hides answer key; invalid attempt returns 422 and writes no evidence; valid attempt writes one evidence row and updates aptitude readiness |
| Nine readiness pillars | P1 | Verified (backend) | Regression seeds user-scoped evidence for all nine pillars and verifies evidence coverage. Frontend presentation and full user journey still require audit |
| Roadmap regeneration data preservation | P0 | Verified | Web API and Android repository no longer delete prior roadmap/task rows; Android active-roadmap and task queries select the newest roadmap; backend and Android CI passed through Quality Gate #94 |
| Zero-experience handling | P1 | Verified | Roadmap analysis passes zero years through without replacing it with one |
| Registration, login, profile retrieval and logout | P0 | Verified (API) | Signup/login/profile/protected-route/logout/session-revocation HTTP suite passed; onboarding/profile-edit UI still requires journey testing |
| Account deletion retryability | P0 | Implemented; PR open | PR #12 includes filesystem-failure/retry regression; historical Quality Gate #65 passed. Not merged; production account-erasure test not run |
| Authentication, JWT and tenant isolation | P0 | Verified (backend) | Algorithm/issuer/audience/expiry, token-version revocation, protected routes and cross-user isolation suites passed |
| Skill gap analysis and learning progress | P1 | Backend contract verified; UI regression added | Learning resources and per-user progress exist. Status/percentage invariants and timestamp reset/restart semantics are covered by authenticated HTTP regressions; Quality Gate #114 passed. New LearningPage start/complete/filter UI test is committed; latest CI pending |\n| Skill provenance | P0 | Verified (backend and Android) | Web self-reported/onboarding skills are unverified; legacy false flags are reset by migration 004; Android high self-reported proficiency no longer sets verified=true; evidence labels shown in client UI |
| Resume upload, analysis and export | P1 | DOCX + print-to-PDF implemented; current CI pending | Added owner-scoped DOCX export from persisted extracted text, private no-store content endpoint and browser print/save PDF view; DOCX parser, cross-user isolation, and ResumePage DOCX/PDF print interaction regressions added. Profile-driven builder and structured work-history CRUD are now implemented; current CI pending; #124 and #125 passed all six jobs |
| Job-description matching | P1 | Implemented; partial verification | Exact catalogue keyword overlap is labelled as an estimate, not semantic ATS matching; test end-to-end with user skills and empty-match cases |
| Mock interviews and feedback | P1 | Verified (backend) | Five-question banks now honor junior/intermediate/advanced/expert and target role; Full Stack gets technical prompts, other roles get explicitly general role-readiness prompts; deterministic rubric is disclosed; regression tests pass |
| Roadmap and Next Best Action | P1 | Implemented; partial verification | Backend runtime QA and persistence pass; inspect UI empty/error states and older-roadmap history browsing |
| Dashboard and analytics | P1 | Evidence provenance verified (Quality Gate #114) | Readiness score mirrors the persisted nine-pillar snapshot or is null; synthetic 25-point baseline and activity-derived score removed; event stream relabeled informational; authenticated API regression checks persisted score/confidence and event counts. Added regression coverage for null/unassessed readiness and dashboard unavailable state; active-roadmap task totals now fall back to saved analytics only when no active roadmap exists. Full visual journey still pending |
| AI/Gemini readiness workflow | P1 | Request reliability implemented; CI pending | Default model gemini-2.5-flash; placeholder keys rejected; transient 429/5xx retries bounded by 12-second timeout; key remains in x-goog-api-key header; mocked retry test added. Live provider call and key presence not verified |
| AI honesty and market data | P1 | Verified | Unsupported market-demand claims now report Not assessed; short-answer early return no longer claims Gemini attribution; malformed model output falls back deterministically |
| Zod security migration | P0 | Verified | Server migrated to Zod 4.6.7; seven route error handlers use `.issues`; backend TypeScript build and test suites pass |
| Server dependency security | P0 | Verified | Latest npm audit: zero vulnerabilities after compatible lockfile fixes and Zod 4.6.7 migration; clean install/build/tests passed |
| Client dependency security | P0 | Verified | Latest npm audit: zero vulnerabilities after patched glob 14.0.9, minimatch 11.0.12 and tar 8.1.5 overrides; clean install/build/tests passed |
| Multer security | P0 | Verified | Upgraded to 2.5.0; upload validation and backend suites pass |
| Android career starter preset data integrity | P0 | Verified | Preset now changes only target role; existing profile fields, skills and projects are preserved; removes fictitious GitHub projects and fixed readiness score; profile-preservation unit test passed in Quality Gate #94 |
| CORS, rate limits and error handling | P0 | Verified (backend suites) | Existing CORS, security, error-handler and tenant-isolation tests pass; review production policy/configuration remains |
| Browser authentication and CSP | P0 | HttpOnly cookie + CSRF implementation committed; CI pending | Browser sessions use HttpOnly cp_session, readable CSRF cookie and X-CSRF-Token; browser-origin login/signup omit JWT from JSON; native Capacitor sends X-Client-Platform=native and retains bearer flow. Vercel CSP blocks inline/eval scripts, frames and objects. Cross-origin HTTPS preview validation remains |
| Opportunity catalog provenance | P1 | Verified (disclosure) | Static match scores are no longer displayed; ROI claims are hidden; list and detail screens disclose that fees, dates, prizes, eligibility and outcomes are not live-verified |\n| Resume builder and export | P1 | Web profile builder + work-history CRUD implemented; CI pending | Users can add/edit/delete employer, role, employment type, location, month dates, current-role status and description; owner-scoped CRUD feeds profile-driven DOCX and browser print-to-PDF exports. Entries are labeled user-reported. Android PDF/DOCX export remains unimplemented |\n| Responsive UI, accessibility and navigation | P2 | Pending | Route-by-route mobile/tablet/desktop and keyboard/screen-reader audit not yet performed |
| CI and builds | P0 | Latest checks running | Quality Gate #114 passed all six jobs for dashboard analytics/learning progress. Later Gemini/resume/browser-auth runs exposed compile/assertion issues that were corrected; current latest-head run #123 is queued/running and must pass before these changes are verified |
| Production deployment and device verification | P0 | Blocked / not run | No production deployment or physical Android device test claimed. Requires deployment and device access/verification |

## Verified implementation record

### Assessment integrity
- Files: `server/src/routes/assessment.routes.ts`, `server/tests/assessment_validation.test.ts`, `server/tests/auth_http_flow.test.ts`, `server/package.json`, `.github/workflows/career_hub_automation.yml`.
- Added `npm run test:assessment-validation` to CI.
- Authenticated API test verifies answer-key non-disclosure, invalid-input 422/no-write behaviour, valid score, one evidence row and readiness update.

### Roadmap data preservation
- Files: `server/src/routes/roadmap.routes.ts`, `server/tests/auth_http_flow.test.ts`.
- Removed deletion of prior roadmap records/tasks during regeneration.
- Integration test generates two roadmaps and confirms earlier roadmap and task remain.

### AI output and key handling
- Files: `server/src/services/ai.service.ts`, `server/tests/ai_queue_and_v1_api.test.ts`.
- Market demand is Not assessed without an external labor-market data source.
- Short-answer early return reports deterministic engine, not Gemini.
- Gemini API key is sent in `x-goog-api-key`, not URL query.
- Gemini readiness JSON is schema-validated; malformed responses use deterministic fallback.
- Live API call and secret presence are not verified; no secret values were retrieved.

### All-nine-pillar regression
- File: `server/tests/ai_queue_and_v1_api.test.ts`.
- Seeds user profile, skills/gaps, resume analysis, projects, aptitude/communication/job-alignment evidence, interview and learning progress.
- Verifies persisted evidence and coverage for technical_skills, resume_ats, projects_github, aptitude, communication, interview, profile, job_alignment and learning_consistency.

### Dependency security
- Files: `server/package.json`, `server/package-lock.json`, `client/package.json`, `client/package-lock.json`, `.github/workflows/career_hub_automation.yml`.
- Multer 2.5.0; Zod 4.6.7.
- Client overrides: glob 14.0.9, minimatch 11.0.12, tar 8.1.5.
- CI runs npm audit on server and client; latest verified audit summaries report zero findings for both.
- Compatible lockfile changes were committed by the guarded dependency-remediation job only after clean installs, builds and targeted tests passed.
- The remediation job is restricted to same-repository PRs, runs after backend/client verification, uses job-scoped contents write, and never force-pushes.

## Latest verification evidence

- Quality Gate #129: failed at an outdated builder source-label assertion after work-history support was added; assertion corrected.
- Quality Gate #130: failed because a content endpoint assertion compared the pre-work-history draft with the updated post-work-history draft; test now compares the updated snapshot.
- Quality Gate #131 will include the corrected work-history HTTP tests, resume UI tests, and new LearningPage/InterviewPage critical-journey tests.

- Quality Gate #113: exact commit `26fd61f063786389f7705bcdbbef66b3e1dbeefe` passed all six jobs.
- Quality Gate #114: commit `081880f60d97336a1d23bd86c82284af0411a2ab` passed all six jobs, including analytics provenance and learning-progress HTTP tests.
- Quality Gates #115–#122 caught and exposed real integration issues (Gemini TypeScript narrowing, HTTP test regex, duplicate `.js` API entrypoint, DOCX filename normalization); each was fixed in subsequent commits. Those failing historical runs are not treated as current verification.
- Quality Gate #123: commit `a30eceda85c2fde1793e40a783684d677d537b1a`; all six jobs passed.
- Quality Gate #124: commit `cd36964a9dbdd976746a70c1a8a3297c92e7df9f`; all six jobs passed, including the native WebView bearer-token regression and browser CSRF flow.
- Quality Gate #125: commit `9808b3d5eb36d807b969181496a9a0f470111647`; all six jobs passed.

- Quality Gate #85: all five jobs passed on the server Zod 4 migration and route compatibility changes.
- Quality Gate #86: backend and client jobs passed; npm audit server/client both zero; Android Gradle unit test job was still in progress at last inspection.
- Compatible lockfile update commit: https://github.com/kabeesh395-oss/career/commit/73f8c2bc75ae6bdc06da0573c611af768dcef11d
- Earlier passing evidence: Quality Gates #79, #80, #82 and #83.
- Historical CI is not substituted for current-head checks.

## Remaining critical work
1. Verify latest-head CI #123 after the resume filename and native WebView auth fixes; debug and rerun if any job fails.
2. Complete frontend critical-journey audit: onboarding/profile, learning sprints, resume export, JD matching, mock interview, dashboard and navigation.
3. Verify browser cookie/CORS behavior on the actual HTTPS deployment; cookie-based auth is not production-verified until then.
4. Verify live Gemini connectivity only if a configured credential exists; do not retrieve or reveal the key.
5. Add structured work-history editing and profile-driven resume generation/export.
6. Obtain review and explicit merge approval for PR #11 and PR #12; neither is merged.
7. Verify production deployment and physical Android behaviour if access is provided.

## Safety and execution policy
- Never modify `main` directly, force-push, merge without explicit approval, expose secrets, delete production data or enable paid services.
- Implemented is not Verified.
- A successful npm audit is not a substitute for GitHub Dependabot alert visibility; that endpoint was unavailable through the connected integration.
- No production release, deployment, physical-device test, or live Gemini call is claimed.

### Android data-integrity and catalog provenance
- Status: Verified in Quality Gate #94.
- Files changed: `app/src/main/java/com/example/careerpilot/data/repository/CareerRepository.kt`, `app/src/main/java/com/example/careerpilot/data/local/CareerDao.kt`, `app/src/main/java/com/example/careerpilot/ui/viewmodel/CareerViewModel.kt`, `app/src/main/java/com/example/careerpilot/ui/screens/OpportunitiesScreen.kt`, `app/src/test/java/com/example/careerpilot/CareerLogicTest.kt`.
- Career starter presets update only the target role, preserve existing profile fields, skills and projects, and no longer insert fake projects or a fixed readiness score.
- Roadmap generation no longer deletes old roadmaps/tasks; active roadmap and task queries are scoped to the newest inserted roadmap.
- Opportunity cards no longer show static match percentages; ROI claims are hidden; catalog and detail screens disclose that provider details are not live-verified.
- The unit test verifies starter-role updates preserve profile data, including zero years of experience and readiness score.

### Profile, skill evidence and interview integrity
- Profile API preserves zero years of experience; onboarding validates target role, experience and canonical skill IDs; unknown skill IDs are rejected.
- Self-reported and onboarding skills are stored with `verified = 0`; migration 004 resets legacy false verification flags for those sources.
- Android skill entry now uses a dedicated `createSelfReportedSkill` helper; proficiency level 5 does not imply independent verification. Android unit tests passed in Quality Gate #110.
- Client skill cards display Verified evidence versus Self-reported status.
- Learning completion analytics are labelled as user-reported progress, not verified mastery.
- Mock interview question selection now honors all four difficulty levels and target role; generic role-readiness prompts are used for non-Full-Stack roles. Evaluation remains deterministic and is disclosed as such.

### Resume and opportunity honesty
- Job-description matching reports profile-only skills as self-reported, removes the invented 65% baseline when no technical requirements are extracted, and labels the result a heuristic rather than employer ATS ranking.
- Android opportunity cards no longer display a static 100% verified claim; static dates, fees, prizes, eligibility and outcomes are disclosed as not live-verified.
- Android resume builder saves profile fields and creates a plain-text draft from saved profile/skills/projects. Known legacy starter-template sample projects are excluded from export. Detailed work-history editing and PDF/DOCX export remain incomplete.
