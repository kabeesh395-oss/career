# Career Hub Android release checkpoint

**Blocked for release.** Continue only Career Hub on [PR #11](https://github.com/kabeesh395-oss/career/pull/11), branch maintenance/daily-2026-12-08. Defer STUDY-MATE until documented readiness. See [feature tracker](CAREER_HUB_COMPLETION_TRACKER.md) for detailed evidence.

## Last verified baseline
1595be98bf1b4350b131cd1cad38073d9d99e3ac passed all six jobs in [CI #444](https://github.com/kabeesh395-oss/career/actions/runs/51113912718), including Android emulator checks after Skill Sprints synchronization fixes. Dependency remediation is on this branch. Account deletion remains a separate PR #12 review.

## Next task
Upgrade AGP 8.9.0 to 8.9.1 and compile/target 35 to 36. Install the matching SDK in CI, remove release debug-key fallback and verify an unsigned bundle without credentials. Preserve app ID, minSdk and data.

## Remaining gates
- Verify backend hosting/configuration. Production root and health probes returned 404. Retest real auth, sync, deletion and failure recovery.
- Remove Gemini and paid paths. Verify core flows offline and without keys. Permit only explicitly free opt-in providers or local Ollama, never automatic paid fallback.
- Verify API 36 behavior, lifecycle, accessibility, offline errors and persistence on device. Reconcile privacy policy, Data Safety and account deletion with observed behavior.
- Require approved upload credentials, signed AAB verification and owner approval before distribution. No merge, deployment or publication authorized here.
