# Red interface and Turnstile integration

## Context

The user supplied a red/white coffee storefront with a centered auth dialog and requested the same visual direction plus Cloudflare. The user has their own Turnstile keys and will enter them locally.

## Changes and decisions

Kept Ant Design and existing account contracts. Added a simple landing page, centered auth modal, red theme and square controls. The menu link leads to a static introduction while catalog functionality remains unfinished.

Turnstile uses the official SDK with explicit rendering and per-attempt token refresh. Backend intercepts five auth POST routes and calls Siteverify with timeouts, failing closed when enabled. Refresh/logout remain available without challenges. Hostnames can be restricted. Public configuration never returns the secret.

Added blank settings to ignored local configuration; protection remains disabled until the user fills keys and enables it. No Cloudflare account or deployment was changed.

## Evidence and limitations

Frontend 21 tests and backend 51 tests pass, including SDK/API transport and mocked upstream verification. Production build passes with a bundle-size warning. HTTP checks confirm current assets, routes, proxy configuration and backend readiness. Source review found no blocking issue.

No browser is connected and real keys are not configured, so visual fidelity, mobile interactions and live challenge handling remain unverified. Next step is entering keys using `docs/turnstile.md`, restarting backend and checking the widget in a real browser.
