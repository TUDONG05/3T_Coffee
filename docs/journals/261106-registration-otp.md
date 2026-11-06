# Registration with email OTP

The user requested OTP email confirmation and selected Gmail App Password SMTP. Replaced direct password registration with a pending-registration flow and a compact four-field form followed by OTP entry. Existing account and Google sign-in behavior is retained.

Pending credentials and OTP are hashed, with five-minute expiry, one-use verification, persistent wrong-guess budgets and resend/hourly limits. Transactions and row locks prevent duplicate consumption; SMTP failure rolls back pending changes. Tests use an explicitly imported fake MailPort, never a production OTP log fallback. New request/response DTO logs redact secrets and registration identifiers.

Backend 65 tests and frontend 24 tests pass. MySQL migration V4 succeeded, and restarted backend health/readiness are UP. An optional SMTP health indicator initially made unrelated health checks fail; disabled that indicator because OTP send failures already return explicit errors, while core readiness depends on the database.

Local Gmail credentials were present and SMTP was enabled for the requested flow. STARTTLS works, but SMTP LOGIN returns 535. No real email was sent; the user was asked to correct the local App Password/account pairing. Browser interactions are unverified because no browser is connected. Automatic deletion of old abandoned pending registrations is deferred; consumed hashes are scrubbed immediately.

Follow-up: the user updated the local credentials. Gmail STARTTLS and SMTP LOGIN now succeed. Restarted backend with the new configuration; health/readiness UP, registration page HTTP 200, SMTP_ENABLED=true. No test email was sent, so actual OTP inbox delivery remains to be confirmed through registration.
