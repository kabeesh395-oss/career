# Career Hub Android release checkpoint

**Blocked for release.** Continue only Career Hub on [PR #11](https://github.com/kabeesh395-oss/career/pull/11), branch maintenance/daily-2026-12-08. Defer STUDY-MATE until documented readiness. See [feature tracker](CAREER_HUB_COMPLETION_TRACKER.md) for detailed evidence.

## Last verified baseline
1595be98bf1b4350b131cd1cad38073d9d99e3ac passed all six jobs in [CI #444](https://github.com/kabeesh395-oss/career/actions/runs/51113912718), including Android emulator checks after Skill Sprints synchronization fixes. Dependency remediation is on this branch. Account deletion remains a separate PR #12 review.

## Changes awaiting verification
Latest implementation 6ac9e092098d0b27e77d311f3f3ef92a104ebc92. AGP 8.9.1 (1bd177f), compile/target 36 (d6abb62), unchanged minSdk, application ID and Gradle wrapper. No signing settings yields an unsigned bundle. Partial settings and known debug defaults are rejected. CI now installs platform 36, checks unsigned AAB structure and tests partial configuration rejection. Existing emulator remains API 35. Workflow YAML and both new shell snippets passed local syntax checks. Remote workflow content matched. No PR run was visible at first lookup. No new Gradle pass or signed artifact claimed.

## Next task
Check Actions on the latest PR #11 head, especially :app:bundleRelease, the signing rejection check and emulator journeys. Resolve failures and record run URL and SHA. Then add API 36 device coverage and test offline core flows with AI disabled.

## Remaining gates
- Verify backend hosting/configuration. Production root and health probes returned 404. Retest real auth, sync, deletion and failure recovery.
- Remove Gemini and paid paths. Verify core flows offline and without keys. Permit only explicitly free opt-in providers or local Ollama, never automatic paid fallback.
- Verify API 36 behavior, lifecycle, accessibility, offline errors and persistence on device. Reconcile privacy policy, Data Safety and account deletion with observed behavior.
- Require approved upload credentials, signed AAB verification and owner approval before distribution. No merge, deployment or publication authorized here.
