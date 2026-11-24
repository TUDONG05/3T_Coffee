# RAG validation — 2026-11-24

Independent validation on `feature/admin-rag-knowledge`.

## Result

Command: `./mvnw.cmd -B -ntp -pl :chatbot-service clean test "-Dqdrant.live=true"`

Finished 17:49:57 Asia/Saigon. **27 tests passed, 0 failures, 0 errors, 0 skipped.** Evidence: `rag-independent-validation.log` and chatbot-service Surefire reports.

| Suite | Passed | Scope |
| --- | ---: | --- |
| ChatbotApplicationTests | 4 | Health/readiness, existing deny rules |
| DocumentParserTest | 4 | UTF-8, chunk overlap, real PDF/DOCX, scanned PDF rejection, size/text limits |
| KnowledgeLifecycleTest | 8 | Durable content, edit/reindex/delete, failed indexing/deletion intent, lease recovery, persisted partial-index cleanup identity, admin authorization, real multipart HTTP upload/download |
| RagClientsTest | 10 | Gemini/Qdrant HTTP contracts, typed retrieval, vector validation, sanitized errors, body deadline/size, persisted index deletion, READY-ID vector filter |
| QdrantLiveTest | 1 | Real local Qdrant create/upsert/filter/query/delete; dedicated randomized collection cleaned up |

## Evidence and corrections

- Earlier shared build contained a Qdrant search variable collision; root renamed request payload and a clean module compile passed, ruling out stale target classes as a remaining defect.
- First validation clean mistakenly included aggregator `-am` and stopped at locked runtime log under root target. Re-ran clean scoped only to chatbot module; no source or database was changed by validation.
- Qdrant health endpoint returned HTTP200 independently before the live test.
- Root subsequently completed real MySQL smoke on isolated port18086: FlywayV1 migration succeeded; Hibernate schema validation and healthUP passed. An ephemeral static RSA key was used only for this smoke process; normal8086 uses Identity verification.

## Real MySQL/HTTP smoke (root verified)

- Anonymous GET401; CUSTOMER403; ADMIN200.
- Multipart upload202 → QUEUED, one persisted chunk.
- Authenticated download bytes exactly matched original.
- Missing Gemini key led to FAILED with a visible error, never fake READY.
- PATCH metadata requeued processing.
- DELETE204 followed by GET404; documents/content/chunks counts all0 after cleanup.
- Isolated smoke JVM14516 stopped. Prior normal chatbot JVM14508 was verified and stopped; normal script now restarts service8086.
- Latest frontend build and65 tests passed.

## Explicit verification limits

- After the user configured the API key and restarted chatbot, a direct real Gemini request returned a 768-dimensional embedding. The full upload → READY → semantic retrieval → deletion flow with real Gemini remains unverified. Automated provider tests use fake HTTP responses; the real Qdrant test uses deterministic test vectors.
- Browser interaction is not part of this validation run; latest frontend build and65 tests passed.
- Exact10MiB file through Nginx gateway and compressed parser adversarial cases are not independently smoke-tested here. Config request cap12MiB plus file cap10MiB is present; parser caps cover common paths.
- Lifecycle suite verifies server-side READY-ID filter contract and exclusion; a20-failed-hits-before-ready scenario can strengthen regression coverage.
