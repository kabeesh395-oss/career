# Android release readiness – December 23, 2026

This is an engineering checkpoint, not a certification or an assertion that the app is production-ready. See the [Android core app quality guidelines](https://developer.android.com/docs/quality-guidelines/core-app-quality), [OWASP MASVS authentication](https://mas.owasp.org/MASVS/controls/MASVS-AUTH-1/) and [storage guidance](https://mas.owasp.org/MASVS/controls/MASVS-STORAGE-1/).

## Scoped improvements in this candidate

- Firebase authentication checks the current provider identity; a missing provider does not authorize a cached account. Concurrent authentication attempts are guarded, sign-out revokes in-flight results, busy state clears, and sign-in/sign-up exceptions no longer claim completion. The local profile path is retained; it does not fabricate a provider account.
- Profile reads and saves use the same isolated offline owner on unconfigured installs, and profile writes reject a stale owner. Local profile feedback is shown only after a successful write. Resume imports bind profile/skill/audit writes to the captured workspace; extracted skill claims are not verified credentials.
- Account recovery uses the configured Firebase provider and only requests a link after explicit confirmation. An offline profile has no email password. The emulator covers dialog behavior and failure when the provider is missing. Delivery and reset completion need a configured test account. Account deletion remains unavailable.
- Automatic backup and device-transfer exclude app-private career records and preferences. This does not delete existing data or claim database-level encryption. See [Android Auto Backup](https://developer.android.com/identity/data/autobackup). Users need an explicitly supported export/restore path before uninstalling or changing devices.
- Interview practice no longer pretends to record speech or inserts fabricated answers when a mic control is tapped. Example insertion is disabled while text is present, and ending a session with an unsent answer asks for confirmation.
- Cloud score serialization does not turn an absent readiness score into 70%; missing/invalid scores are handled without inventing evidence. Restore inserts only missing account-owned skill names; repeated skill saves reuse the owned row instead of creating a second one. Existing historical cloud records are not migrated or deleted.
- Existing dashboard and account-entry interaction tests and screenshots cover actual Android emulator routes, reduced-motion behavior, theme rendering and offline local profile entry. Re-run the exact candidate CI before claiming this candidate passes.

## Unresolved release gates (do not hide)

- Valid production Firebase project/provider configuration and Google sign-in credential exchange are not verified. The candidate Firestore rules now cover the Android client's profile/current, skills, and projects paths for the authenticated owner, without adding delete access. Verify owner and non-owner access against the emulator and validate the deployed rules before promising cross-device sync. Do not deploy rules automatically.
- Live email delivery and password reset completion, account deletion including applicable remote/local records, and production privacy/recovery workflow remain not implemented/verified. Do not advertise them as working or publish until product and policy requirements are met.
- Current unsent interview draft remains in ViewModel memory; process death or force-stop can lose unsent text. Committed responses remain transactionally stored and retry tests cover idempotent saved-turn recovery. Durable, owner-scoped encrypted draft recovery is a separate task requiring interruption/restart tests.
- Android Keystore protects provider keys; Room data is not independently encrypted. Review local storage threat model and release privacy requirements before claiming standards conformity.
- Exact release bundle CI uses unsigned verification. A real upload-signing key, Play Console setup, install/upgrade on a physical phone, accessibility and larger/smaller devices, performance and interruption stress tests are outstanding.
- Live Gemini and hosted web/backend endpoints were not verified by offline Android CI. The offline deterministic practice path must be described accurately; no manual hosting or data deployment was performed.
