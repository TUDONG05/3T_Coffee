# Email OTP registration

Registration becomes two steps: name/email/password/confirmation, then a six-digit email verification code. Phone and address remain editable in the account profile. Gmail SMTP with an App Password supplies email delivery; credentials stay in local environment configuration.

- [x] Store pending registration separately from users, with a password hash and expiring hashed OTP. Do not create a user/session until verification succeeds.
- [x] Require OTP for every password-based registration; remove the old direct-registration bypass. Existing users and Google sign-in retain current behavior.
- [x] OTP expires in five minutes, is single-use, allows at most five incorrect attempts, and has a 60-second resend cooldown plus per-email sending limits. Resend invalidates the previous code; failed guesses persist across transactions.
- [x] Provide start, verify and resend endpoints; Turnstile protects all three when enabled. Mail errors do not report successful delivery or create users. OTP is not returned by APIs or logged outside explicit test fakes.
- [x] Build a compact two-step form with visible labels, required marks, expiry/resend state, edit-email navigation, and preserved auth/session guards. Passwords are never saved in browser storage.
- [x] Configure Gmail SMTP port 587 with authentication, required STARTTLS and bounded timeouts; fail registration with a useful error until credentials are valid.
- [x] Run backend OTP/auth regression tests, frontend tests/build, source review, and MySQL migration/runtime health checks.
- [x] Confirm Gmail STARTTLS and SMTP authentication after user corrected local credentials. Authentication succeeds, SMTP is enabled, and backend has been restarted with the updated settings.
- [ ] Confirm actual OTP inbox delivery through registration. No email was sent during connection/authentication checks.
- [ ] Verify modal/OTP interactions in a real browser; no browser is connected to tooling.

API contract: POST /api/auth/register returns 202 {registrationId,email,expiresIn,retryAfter}; POST /api/auth/register/verify {registrationId,otp} returns 201 TokenResponse; POST /api/auth/register/resend {registrationId} returns the pending response. Errors use ProblemDetail title 'Registration verification failed' and appropriate 400/409/429/503 statuses, with optional retryAfterSeconds for cooldown errors.

Status: implementation and automated checks complete. Gmail authentication succeeds after user corrected the credentials; backend restarted, health/readiness UP and registration page HTTP 200. Actual inbox delivery remains unverified. Backend 65/65 tests and frontend 24/24 tests pass; production build passes. MySQL Flyway V4 applied successfully. Source review and test audit found no high-priority issue. Optional abandoned pending-row cleanup remains a follow-up; successful verification scrubs consumed hashes immediately.
