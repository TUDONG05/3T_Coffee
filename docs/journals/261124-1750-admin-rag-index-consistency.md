# RAG upload needed a failure model, not just an upload button

**Date**: 2026-11-24 17:50 (Asia/Saigon)
**Severity**: High
**Component**: Admin knowledge documents, Gemini embeddings, Qdrant indexing
**Status**: Ongoing verification

## What Happened

Implemented `/admin/knowledge` with document upload, metadata editing, download, deletion, reindexing and semantic retrieval. Original files and chunks live in MySQL; real Gemini and Qdrant HTTP clients perform indexing. The compact admin toolbar, live search and pagination follow the existing UI.

Review exposed failures that ordinary successful-upload tests would miss: startup recovery could steal another worker's active document, a stalled provider body could hang processing, and partially written vectors could survive configuration changes.

## The Brutal Truth

The frustrating part is how convincing a successful upload screen can be while the index underneath is wrong. Calling a document `READY` is a correctness promise. We had to make that promise durable across crashes, failed batches and retries before treating this as usable RAG management.

## Technical Details

- `KnowledgeService` now uses row-lock claims, owner tokens, five-minute leases and 30-second heartbeats. Recovery only touches expired work.
- The full attempted Qdrant collection identity is committed **before** remote upsert. Deletion therefore knows where a failed partial batch went.
- Qdrant filters compatible `READY` document IDs before top-K selection. Otherwise 20 failed-document chunks could crowd out every valid source.
- `RagHttp` bounds response bytes and the entire request deadline; a header-only timeout was insufficient.
- Frontend build and 65 tests passed. A later backend run caught `Duplicate local variable payload`; that source error was corrected before independent validation.

## What We Tried and Root Cause

Initial state transitions described the happy path, not ownership or external side effects. Post-filtering search results and recording index identity only after success both failed under partial writes. Deterministic point IDs alone did not solve either problem.

We chose durable database state plus fenced Qdrant mutations rather than introducing a separate message broker. This fits the current service, at the cost of holding a database connection during bounded vector writes.

## Lessons Learned

Test interruption and cleanup as first-class operations. Never equate mocked provider tests with a real paid API run. Parser resource limits and admin authorization belong in the backend, not just the upload form.

## Final Verification and Next Steps

Independent backend validation passed **27/27 tests**, including the real Qdrant create/upsert/filter/delete contract. Frontend passed **65/65 tests** and its production build. Real MySQL V1 migration/schema validation and API authorization, upload, download, edit and delete smoke checks passed; the disposable sample was removed. The main service reports `UP` on 8086. The proxy returns 401 without credentials, and rejection of the isolated smoke signing key confirms the main service uses Identity verification.

Gemini's local key remains empty, so root must still verify upload → `READY` → source retrieval → deletion against the real Gemini API after the user configures credentials. Browser interaction was unavailable and remains unverified. Do not claim either gap passed. No credentials belong in this journal or Git.
