# Privacy Architecture & GDPR Compliance

## 1. Zero-Cloud Privacy Model

Candidate career documents (resumes, cover letters, self-evaluations, interview transcripts) represent sensitive personal data. Standard cloud-based career platforms send raw PDF text to remote cloud APIs, exposing:
- Full candidate names, addresses, phone numbers, email addresses
- Complete employment histories and corporate names
- Academic records and grades

CareerHub resolves this fundamental privacy violation through an **Edge-First Architecture**:

```
[Candidate PDF Document]
          |
          v
[On-Device Tokenizer & PII Sanitizer]
          |
          +---> [Local Storage (SQLite WAL Mode)] -> Data stays on device
          |
          +---> [Qualcomm Hexagon NPU Inference]  -> On-device INT8 Model
          |
   (No Remote Transmission of Personal Data)
```

## 2. Key Privacy Guarantees

1. **Client Isolation**: Every table in CareerHub enforces strict `user_id` separation. No user can view or query another user's documents or evaluations.
2. **Zero Client Secret Exposure**: No API keys or credentials are baked into client distribution builds.
3. **Account & Data Deletion**:
   - Account deletion is available through the Profile page and `DELETE /api/user/delete`; the API requires the current password and explicit confirmation in the UI.
   - The API validates every stored resume path and removes resume files before deleting account records in a SQLite transaction. Missing files are treated as already-cleaned files, making interrupted requests safe to retry.
   - If a resume file cannot be removed, the API returns `DELETION_FAILED` and preserves the account and database records so cleanup can be retried. Filesystem operations and SQLite transactions cannot form one atomic transaction; a database failure after file removal can leave account records present while the corresponding resume file is already removed.
   - Associated database records are deleted in the transaction, with foreign-key cascades as configured by the schema.
4. **Offline Resilience**: The system operates with full deterministic capability even when network connectivity is severed.

## 3. Browser Authentication Token Storage

The web client currently stores its signed session JWT in `localStorage` (`cp_token`) so it can restore a session after a page reload. The API client sends the token in the `Authorization: Bearer` header. Any JavaScript executing in the application's origin, including script injected through an XSS vulnerability or a compromised dependency, can read that storage and use the token until it expires or is revoked. Treat this as a known exposure: prevent untrusted HTML/script injection, keep dependencies reviewed, and deploy the web client over HTTPS.

Moving the JWT to an `HttpOnly` cookie would reduce direct JavaScript access, but changes the authentication boundary and requires an explicit CSRF defense, credentialed CORS/origin policy, cookie `SameSite`/`Secure` settings, and compatibility checks for web, Android/Capacitor, custom API URLs, and deployment domains. This repository keeps the current Bearer-token design; a cookie migration should be evaluated as a separate authentication design change.
