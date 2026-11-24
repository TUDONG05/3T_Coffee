---
title: Admin RAG Knowledge
status: in-progress
implementation_status: completed
external_validation: pending-gemini-key
priority: P1
effort: large
branch: feature/admin-rag-knowledge
tags: [rag, admin, gemini, qdrant]
created: 2026-11-24
---
# Admin RAG Knowledge Implementation Plan

> Execute with focused workers and review/testing gates per ck-cook.

Goal: ADMIN uploads PDF/DOCX/TXT/MD, manages metadata/files, indexes real Gemini embeddings in Qdrant, retries failed jobs, and tests semantic retrieval with source excerpts.
Architecture: chatbot-service owns MySQL document/blob/chunk data, admin-only JWT HTTP APIs, persistent queued states and background processing. Gemini embedding-001 with configurable dimensions (768 default), Qdrant cosine collection, deterministic UUID point IDs and document_id payload. No secrets in UI or logs. No chat generation in this scope.
Spec: docs/rag-document-management-plan.md; user approved full Gemini + Qdrant scope.

## Ownership and contracts
- Backend lifecycle worker owns knowledge entity/repo/service/controller/parser/config/migrations/tests and chatbot pom/security. Separate interfaces RagEmbeddingGateway and RagVectorGateway supplied by integration owner.
- Integration owner (root) owns gateways/HTTP clients, configuration/Compose/docs, API client multipart/blob support and gateway contract tests.
- UI worker owns AdminKnowledgePage, App navigation, Auth redirect allowlist, Vite proxy and knowledge page styles/tests.

## API
GET /api/knowledge/documents?q=&page=&size= : Spring Page-like content,totalElements,totalPages,number,size
POST /api/knowledge/documents : multipart file,title,description -> 202 DocumentDetail
GET /api/knowledge/documents/{id} : DocumentDetail with text preview
PATCH /api/knowledge/documents/{id} : {title,description}; refuse while processing; metadata edit queues reindex
POST /api/knowledge/documents/{id}/reindex : ->202, refuses concurrent processing
DELETE /api/knowledge/documents/{id} : ->204 only after vectors deleted, preserve retryable record on failure
GET /api/knowledge/documents/{id}/download : attachment bytes, authenticated
POST /api/knowledge/search : {query} -> [{documentId,title,filename,chunkIndex,text,score}]
GET /api/knowledge/config : {embeddingConfigured,embeddingModel,dimensions,vectorStoreConfigured}; no secrets
Document: id(Long),title,description,filename,contentType,fileSize,status(QUEUED/PROCESSING/READY/FAILED/DELETING),errorMessage,chunkCount,createdAt,updatedAt,deletionRequested,embeddingModel,embeddingDimensions; detail includes textPreview. Internal index identity/owner/lease are persisted, not client-controlled.

## Tasks
- [x] Write failing lifecycle/parser/auth and client contract tests; implement bounded file/text parsing and overlapping chunks. Tests present; final aggregate run tracked separately below.
- [x] Persist files/metadata/chunks with Flyway; durable queued work resumed after restart; handle external failure explicitly, never fake READY. Lease/recovery, failed partial-index cleanup and deletion-intent regressions pass.
- [x] Gemini client: API key header, timeout, model/dimension validation, RETRIEVAL_DOCUMENT/QUERY, bounded inputs, vector normalization.
- [x] Qdrant client: create/validate cosine collection, upsert deterministic points, delete by document filter wait=true, query source payload. Validate failures and shape.
- [x] JWT admin-only endpoints, Identity URL env, multipart caps, JSON error handling, PDFBox/POI parser limits.
- [x] Admin UI list/upload/edit/detail/download/delete/reindex/search preview, polling only while work pending, stop/cancel stale results on unmount/account change.
- [x] Frontend multipart/blob support retains existing refresh/session protections; add regression tests.
- [x] Build/test backend + frontend; review boundaries, failures and concurrency; document real integration verification vs configured dependencies. Backend 27/27, frontend 65/65, build passed; real Qdrant and MySQL/API smoke passed. Real Gemini remains separately pending below.

## Acceptance and review focus
No CUSTOMER access; upload <=10MiB and parsed text bounded; scanned PDF reports OCR needed. Titles escaped by React, filenames normalized for downloads. State is READY only after acknowledged Qdrant upsert. No vector or record deleted mid-processing. External errors sanitized. Missing configuration produces FAILED with retry, not fake success. Deletion failure keeps record. Retrieval returns only READY documents with source excerpts. Local Gemini/Qdrant integration needs working supplied credentials/services; do not invent them.

## Delivery status and scope changes

Implementation tasks: 8/8 complete. Implementation, automated verification and available local integration checks are complete. Overall status stays in-progress solely for the external Gemini key-backed smoke; this is not a claim of full real-provider end-to-end verification. No multi-phase files for this feature; this file is the full sync-back source.

- Accepted expansion: full Gemini embedding and Qdrant indexing, not document storage only. Reason: explicit user selection. Impact: external credentials/runtime and index consistency tests required.
- UI base: includes prior `feature/ui-redesign` commit `7338039` to preserve approved navigation and compact list layouts.
- Review-driven hardening: owner/lease heartbeat, durable deletion intent, persisted attempted collection identity, bounded provider body/deadline, server-side READY source filtering. These are acceptance requirements, not optional follow-ups.

| Check / risk | Evidence / status | Owner and next action |
| --- | --- | --- |
| Frontend build and regression | Latest build passed; 65/65 tests passed | Closed for current sources |
| Backend final tests | Independent chatbot module suite: 27/27 passed, including lease/partial-index and provider contract cases | Closed for current sources |
| Real Qdrant contract | `QdrantLiveTest` passed create/upsert/READY-ID-filtered retrieval/delete against local Qdrant; dedicated collection cleaned | Closed; service available on 6333 |
| MySQL runtime | MySQL 8.0 Flyway V1 applied; disposable HTTP smoke on 18086 verified 401 anonymous, 403 CUSTOMER, 200 ADMIN, upload202, exact download, missing-key FAILED, edit→QUEUED, delete204 then404; all three document tables empty after cleanup | Closed; main 8086 restart uses real Identity, no smoke signing keys |
| Final code review | No critical/high issues after owner lease, body deadline, durable attempted index identity and server-side READY filtering fixes | Closed for current sources |
| Main runtime and Compose | 8086 health UP; `/admin/knowledge` HTTP200; Vite documents API anonymous401; main rejects smoke signing key401; Compose example config validation passed | Closed for current runtime |
| Browser interaction | Browser inventory empty and in-app browser unavailable | Root/user: check `/admin/knowledge` interactively when browser available; automated frontend/build checks passed |
| Gemini real end-to-end | API key remains blank; user will configure locally | Root/user: configure key, restart chatbot, upload→READY→source retrieval→delete smoke |

Implementation complete; external acceptance still pending: [ ] Gemini key-backed upload→READY→semantic-source retrieval→delete. Keep this check open until run with working credentials. No fake embeddings were used to claim real Gemini success.
