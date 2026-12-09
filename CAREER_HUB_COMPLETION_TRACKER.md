# Career Hub Completion Tracker

Last updated: 2026-12-09
Repository: kabeesh395-oss/career
Execution branch: maintenance/daily-2026-12-08 (existing isolated PR branch; main is not modified)

This tracker records evidence, not UI presence. A feature is VERIFIED only after its frontend, API, persistence, validation, relevant user journey, and applicable checks have been exercised.

## Current execution queue

| Task | Priority | Status | Evidence / next action |
|---|---:|---|---|
| Aptitude answer-ID validation | P0 | Verified | Exact q1–q5 validation and schema regression passed in Quality Gate #74; authenticated valid/invalid submission and no-persist-on-invalid path passed in auth HTTP suite |
| Assessment API integration and persistence regression | P0 | Verified | Authenticated GET hides answer key; invalid arbitrary IDs return 422 without evidence persistence; valid attempt saves one record and updates aptitude readiness pillar (Quality Gate #74) |
| Account deletion retryability | P0 | Implemented | PR #12; CI run #65 passed; review and integration still required |\n| Roadmap regeneration data preservation | P0 | Verified | Removed destructive deletion of prior roadmaps/tasks; authenticated HTTP regression generated two roadmaps and verified first roadmap and task remain (Quality Gate #74) |
| Authentication/session revocation | P0 | Implemented | Existing auth regression suites reported passing in PR CI; physical-device flow not verified |
| Nine readiness pillars: evidence and scoring provenance | P1 | Pending | Audit readiness calculation, evidence source, confidence and UI mapping |
| Registration, login, onboarding and profile journeys | P1 | Pending | Trace UI → API → database → validation and test end-to-end |
| Roadmap and Next Best Action | P1 | Pending | Verify deterministic inputs, persistence and honest empty/error states |
| Skill gaps and learning sprints | P1 | Pending | Verify catalogue, user ownership, progress persistence and completion |
| Resume upload, parsing, ATS analysis and builder | P1 | Pending | Verify file validation, privacy, analysis provenance and edit/export journey |
| Job description matching | P1 | Pending | Verify keyword matching limits and no fabricated semantic claims |
| Mock interviews and feedback | P1 | Pending | Verify question generation, answer submission, evaluation provenance and persistence |
| Dashboard and analytics | P1 | Pending | Verify API-backed metrics and failure states; no fabricated metrics |
| AI/Gemini workflows | P1 | In Progress | Honest market-demand and model attribution verified; Gemini key moved from URL query to x-goog-api-key header with mocked-fetch regression in Quality Gate #74; provider response schema and all feature workflows still need audit |
| Authorization, XSS/CSRF, injection and rate limits | P0 | Pending | Full route/middleware audit and regression suite |
| Responsive accessibility and navigation | P2 | Pending | Run route-level UI audit and responsive checks |
| Production build, CI and deployment | P0 | In Progress | Quality Gate #74: backend build/tests and client build/tests passed; Android unit tests still running at tracker update; production deployment and device checks not yet verified |

## Today's implementation record

### Aptitude answer-ID validation
- Status: Verified in Quality Gate #74.
- Files changed: `server/src/routes/assessment.routes.ts`, `server/tests/assessment_validation.test.ts`, `server/package.json`.
- Change: request schema now requires exactly the five server-defined IDs; unknown IDs, missing IDs, arbitrary five-key payloads and non-string answers are rejected.
- Test added: `npm run test:assessment-validation`.
- Test result: Passed in Quality Gate #74.
- Additional integration coverage: authenticated GET questions, answer-key non-disclosure, invalid submission returns 422 without evidence persistence, valid submission persists one evidence row and updates aptitude readiness pillar. Passed in Quality Gate #74.

## Verification policy
- Implemented is not Verified.
- Historical CI runs are not evidence for new commits.
- No merge, release, production data deletion, paid service activation or external publishing is authorized by this tracker.

### AI output honesty
- Status: Implemented; CI verification pending.
- Files changed: `server/src/services/ai.service.ts`, `server/tests/ai_queue_and_v1_api.test.ts`.
- Deterministic career analysis now reports market demand as `Not assessed` because no labor-market data source is connected.
- Short interview answers no longer claim Gemini was used when the function returns before making an API request.
- Regression assertions added to `npm run test:phase3`.
- Test result: Passed in Quality Gate #74 backend verification, including mocked Gemini request header assertion.

### Roadmap history preservation
- Status: Verified in Quality Gate #74 backend suite.
- Files changed: `server/src/routes/roadmap.routes.ts`, `server/tests/auth_http_flow.test.ts`.
- Regenerating a roadmap no longer deletes prior roadmap records or tasks.
- Regression test generates two roadmaps for one authenticated user and verifies the earlier roadmap and its task remain stored.
- Fresh-graduate experience of zero is now passed through as zero instead of being replaced with one year during roadmap generation.
