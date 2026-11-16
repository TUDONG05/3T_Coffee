# Ant Design migration

Scope: migrate the existing React/TypeScript account interface to Ant Design. Preserve Vietnamese copy, coffee branding, routes, Google Identity button, native form constraints, API payloads and session lifecycle.

- [x] Install Ant Design 6 and icons; configure `vi_VN` in the root ConfigProvider and shared coffee theme tokens in `frontend/src/theme.ts`.
- [x] Replace shared fields with Input/Input.Password/Input.TextArea and Form.Item, notices with Alert, submit controls with Button. Preserve native form submission, FormData, HTML constraints and disabled fieldsets by design.
- [x] Use Tabs for authentication navigation, Ant Design buttons for actions, and Table, Tag, Avatar, Empty and Modal for customer administration. Preserve server pagination, search, retry, self-lock prevention and saving guards. Load CustomersPage lazily.
- [x] Remove obsolete control CSS and scope remaining table styles. Retain responsive layout rules and focus/label support.
- [x] Run existing frontend tests (17 passing) and production build; review changes for API or auth contract changes.
- [x] Check runtime HTTP responses (frontend/modules 200, backend UP, API proxy responds) and server rendering of labels, field names/types, validation attributes, disabled submit and Alert.
- [ ] Verify public pages, account flows, mobile layout and administration interactions in a browser. CUA browser tooling was unavailable in this session; visual behavior and interactions remain unverified.

Acceptance: existing account flows retain their contracts; visible controls use antd, theme and locale are shared, admin pagination remains server-driven, errors/retries/loading remain available, and checks pass.

Backend implementation, database and auth/session services are outside this change.

Status: implementation complete; automated frontend checks passed. Browser verification remains outstanding due to unavailable CUA tooling. These checks do not establish end-to-end account or administration behavior after migration.

Build limitation: Vite still reports a nonblocking chunk-size warning. After lazy-loading CustomersPage, the initial bundle is 665.28 kB raw / 218.00 kB gzip; the CustomersPage chunk is 357.53 kB raw / 113.36 kB gzip.
