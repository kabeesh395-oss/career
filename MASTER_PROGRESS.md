# Career Hub Android release checkpoint

**Blocked for release.** Continue only Career Hub on [PR #11](https://github.com/kabeesh395-oss/career/pull/11), branch maintenance/daily-2026-12-08. Defer further STUDY-MATE release work until documented readiness (owner explicitly requested a UI upgrade for both apps). See [feature tracker](CAREER_HUB_COMPLETION_TRACKER.md) for detailed evidence.

## Last verified baseline
1595be98bf1b4350b131cd1cad38073d9d99e3ac passed all six jobs in [CI #444](https://github.com/kabeesh395-oss/career/actions/runs/51113912718), including Android emulator checks after Skill Sprints synchronization fixes. Dependency remediation is on this branch. Account deletion remains a separate PR #12 review.

## Changes awaiting verification
Release configuration implementation 6ac9e092098d0b27e77d311f3f3ef92a104ebc92. AGP 8.9.1 (1bd177f), compile/target 36 (d6abb62), unchanged minSdk, application ID and Gradle wrapper. No signing settings yields an unsigned bundle. Partial settings and known debug defaults are rejected. CI now installs platform 36, checks unsigned AAB structure and tests partial configuration rejection. Existing emulator remains API 35. Workflow YAML and both new shell snippets passed local syntax checks. Remote workflow content matched. No PR run was visible at first lookup. No new Gradle pass or signed artifact claimed.

## Next task
Check Actions on the latest PR #11 head, especially :app:bundleRelease, the signing rejection check and emulator journeys. Resolve failures and record run URL and SHA. Then add API 36 device coverage and test offline core flows with AI disabled.

## Remaining gates
- Verify backend hosting/configuration. Production root and health probes returned 404. Retest real auth, sync, deletion and failure recovery.
- Remove Gemini and paid paths. Verify core flows offline and without keys. Permit only explicitly free opt-in providers or local Ollama, never automatic paid fallback.
- Verify API 36 behavior, lifecycle, accessibility, offline errors and persistence on device. Reconcile privacy policy, Data Safety and account deletion with observed behavior.
- Require approved upload credentials, signed AAB verification and owner approval before distribution. No merge, deployment or publication authorized here.

## Android UI update — 2026-12-23
- Career [dashboard UI commit](https://github.com/kabeesh395-oss/career/commit/07138b36e09af19016af67eff3dd2097ff54f417): responsive tool grid, wrapped metric badges, accessible action sizing and honest target-role empty state. Existing tagged elements and navigation destinations retained by source comparison. [CI](https://github.com/kabeesh395-oss/career/actions/runs/51201213332) was in progress; no emulator or Gradle pass claimed.
- Owner-requested STUDY-MATE UI-only work on [PR #8](https://github.com/kabeesh395-oss/STUDY-MATE/pull/8): [home screen commit](https://github.com/kabeesh395-oss/STUDY-MATE/commit/ce1353272fb914e1e060782c1a9d424861b5f83d) and [tile regression tests](https://github.com/kabeesh395-oss/STUDY-MATE/commit/cc61b290f6407078f744b2e84125f451417437b2). Removed fabricated weekly stats and hardcoded profile name. Source routes/tags retained. Verify CI and small-screen light/dark behavior; tests not executed locally because SDK unavailable.
- Continue Career Hub release gates first; do not assume screenshots, device layout, or build success without verification.

## Emulator screenshot and motion follow-up
- Career Hub: shared rounded/tonal insight cards, animated bottom navigation selection, light/dark contrast. CI now captures real screenshots after a clean debug APK launch and verifies the dashboard accessibility tree. It then runs previous Android journeys. Screenshot scripts refuse destructive resets outside a CI emulator.
- Previous CI [51201529262](https://github.com/kabeesh395-oss/career/actions/runs/51201529262) verified Android unit tests, debug APK and unsigned API 36 bundle; connected device checks were still running at checkpoint. Verify latest PR head and screenshot artifacts before reporting new build or image success.
- STUDY-MATE UI follow-up authorized by owner; preserve release order for other work.

## Real emulator review — 2026-12-23
- Career Hub `ebaf0bd1059254c48ac020ed9f5e2926af191d4e`: [CI #453](https://github.com/kabeesh395-oss/career/actions/runs/51202735032) all six jobs passed, including API 36 unsigned AAB, Android unit and instrumentation journeys; [actual dark/light screenshots](https://github.com/kabeesh395-oss/career/actions/runs/51202735032/artifacts/17609093121).
- STUDY-MATE `36bbd0ded16998807e82611be7938c22277932fb`: [CI #27](https://github.com/kabeesh395-oss/STUDY-MATE/actions/runs/51202785124) both jobs passed, including debug APK, unit tests and [actual dark/light screenshots](https://github.com/kabeesh395-oss/STUDY-MATE/actions/runs/51202785124/artifacts/17607469530).
- Visual review found duplicated Career roadmap labels and STUDY-MATE import text contrast / overlay obstruction. Follow-up commits `247ac5da01e83f7580c395d450e067ef79355cc4` and `6c4dfedbfd348ce52fa61abd8d299555d14d611e` correct these. Latest CI still needs verification. Continue checking light/dark screenshots and core release gates; no signed release or production approval claimed.

## Free-first policy — 2026-12-23
- Verified Career visual fixes [CI #455](https://github.com/kabeesh395-oss/career/actions/runs/51205527323) completed successfully; STUDY-MATE visual fixes [CI #28](https://github.com/kabeesh395-oss/STUDY-MATE/actions/runs/51205489337) completed successfully, with screenshot artifact available.
- Career backend and Android Gemini transport retired: saved legacy keys cannot activate calls, deterministic scoring remains available and market research honestly reports unavailable. No new paid cloud provider. Legacy saved key may be cleared by its owner in Integrations. Tests updated to assert zero network calls with a legacy key.
- Local TypeScript syntax checks passed; isolated readiness/provider contract passed (stubbed DB dependency, no DB access, fetch blocked). Full Android and backend CI on new commit pending. Verify before claiming release.
- Next: Check exact new head CI and fix failures; review remaining legacy UI/data attribution and alternative free providers, then continue production readiness gates.

## Free AI session integration — 2026-12-23
- Branch maintenance/daily-2026-12-08; parent fb47607be20111058de027a9834a8efbe7c2c15f. Previous CI #456: in_progress/null.
- Added opt-in Android OpenRouter fixed free model with zero-price routing, no paid fallback, no stored key, bounded requests and offline fallback. Resume parsing, bullet rewriting, cover letters and interview integration use the new client. Integrations screen displays privacy disclosure and session status; legacy Gemini remains disabled.
- Regression tests added for opt-in / clear and fixed free model. New CI pending; real provider call requires owner-supplied key in the app. Backend remains offline/deterministic.
- Next: verify this exact head Android/build/test results, exercise Settings and free-provider failure paths, then verify real authorized free call and signed release readiness.
