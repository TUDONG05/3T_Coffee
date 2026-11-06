# Red and white interface with Cloudflare Turnstile

The supplied screenshot defines the visual direction: red accents, white panels, neutral backdrop, squared controls and a centered login/register dialog over a simple coffee landing page. Keep the 3T Coffee identity, existing account flows and Ant Design components.

- [x] Restyle shared theme, landing navigation and authentication dialog; retain close/reopen behavior and mobile scrolling rules.
- [x] Load the official Turnstile SDK with explicit rendering, error/retry/expiry handling and widget cleanup.
- [x] Fetch public configuration from the backend; pass a one-use token in `X-Turnstile-Token` on login, registration, password recovery/reset and Google login. Reset after each attempted submission.
- [x] Verify tokens server-side before processing protected auth requests, with bounded timeouts and fail-closed errors when enabled. Leave refresh/logout unchallenged.
- [x] Expose environment configuration and setup instructions. User supplies their own keys; secret stays server-side and protection defaults disabled until configured.
- [x] Run frontend tests/build and backend verification tests; inspect runtime HTTP and available browser surfaces.
- [ ] Verify visual desktop/mobile layout and actual Cloudflare challenge lifecycle in a browser after user provides keys. Browser inventory was empty; no real challenge was attempted.

Acceptance: screenshot-inspired red/white interface, working existing account contracts, genuine Cloudflare widget rather than a simulated success badge, and server verification required whenever Turnstile is enabled. No Cloudflare account creation or deployment is required.

Status: implementation complete. Frontend 21/21 and identity backend 51/51 tests pass; production build passes with Vite's nonblocking chunk-size warning. Runtime public routes/modules return HTTP 200, backend readiness is UP, and config reports disabled with no secret exposure. Source review found no blocking defects. Real-key and visual verification remain outstanding.
