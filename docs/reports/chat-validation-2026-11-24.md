# User AI chatbot validation

Feature: `feature/user-ai-chatbot`. Work started 24/11/2026; independent backend run finished **25/11/2026 00:06:55 Asia/Saigon**.

## Result

Independent full chatbot module regression: **46 tests passed, 0 failures, 0 errors, 0 skipped**. Includes an actual local Qdrant contract test. No implementation files changed during this validation.

```powershell
.\mvnw.cmd -B -ntp -pl :chatbot-service test '-Dqdrant.live=true'
```

Evidence: `target/chat-independent-validation-final.log`; Maven `BUILD SUCCESS`, duration 39.418 seconds. Previous run also passed 45/45 before the bounded-retry test was added. No competing Maven job ran against the shared module target.

| Suite | Passed | Coverage |
| --- | ---: | --- |
| ChatAccessGuardTest | 2 | Per-client rate window, concurrency permits and release |
| ChatCatalogClientTest | 1 | Canonical available catalog products, ranking and bounded fields |
| ChatClientAddressTest | 4 | Separate trusted-proxy clients, spoofed headers ignored, malformed literals rejected, IPv6 and DNS failure fallback |
| ChatHttpTest | 3 | Guest access, admin knowledge remains protected, invalid history/body limits, chunked oversized body, sanitized provider failure |
| ChatServiceTest | 5 | Grounding candidates, canonical selections, conversation validation and outage behavior |
| ChatbotApplicationTests | 4 | Public health/readiness and closed reserved/management endpoints |
| DocumentParserTest | 4 | Existing PDF/DOCX/text limits and extraction behavior |
| KnowledgeLifecycleTest | 8 | Existing persistence, indexing, retry/delete, lease recovery and admin document HTTP behavior |
| GeminiChatClientTest | 4 | Structured request/history/context, malformed/blocked/oversized replies, sanitized errors/missing key, one bounded retry after transient 503 |
| QdrantLiveTest | 1 | Real local collection creation, upsert, filtered query and deletion; dedicated collection cleanup |
| RagClientsTest | 10 | Existing embedding/vector contracts, bounds, deadline, cleanup identity and READY filtering |
| **Total** | **46** | **All passed** |

## Risk checks and elimination

- **Public chat might expose admin APIs:** eliminated by HTTP regression: anonymous chat succeeds while `/api/knowledge/documents` returns 401; reserved business and management endpoints retain their prior protection.
- **Gateway might combine all shoppers into one rate-limit identity:** initial review found `remoteAddr` alone identifies Nginx rather than the shopper. Current code accepts `X-Real-IP` only when the directly connected address matches the explicitly configured trusted proxy hostname. Four resolver tests prove separate trusted clients, direct spoof rejection and fail-closed behavior. No arbitrary `X-Forwarded-For` trust.
- **Generated cards/sources might invent data or replay the wrong conversation:** service/client tests constrain IDs against server candidates; widget worker reports six conversation tests covering bounded complete pairs, canonical recommended names/prices in history, retry and reset/disposal stale-response guards. This does not prove every model sentence is factually correct.
- Existing RAG and parser suites passed together with chat, ruling out the observed test-level regressions in shared service security/transport and lifecycle code.

## Other evidence and limits

- UI worker reported latest frontend build and **76/76 tests passed**. This independent run did not repeat frontend tests.
- Qdrant was tested against the actual local service. Gemini HTTP behavior was tested with a local fake provider, including transient 503 then success. Root observed real `gemini-2.5-flash` generation returning 404/deprecation despite model discovery listing it; the default/config was changed to `gemini-3.8-flash`. Root then observed real generation requests returning provider 503/high demand. Successful real Gemini chat and real Catalog/RAG conversation smoke remain unverified; model listing and mocked success are not real generation evidence. The implementation makes at most one retry for transport/502/503/504 failures, with a 20-second deadline per attempt and 750 ms backoff.
- Browser interaction was not validated here. No working browser automation surface was available in the preceding session; do not describe the widget as visually or interactively smoke-tested without fresh browser evidence.
- The guest corpus is every compatible READY knowledge document. Treat uploaded customer-facing knowledge as reviewed/public content; no separate publication workflow was implemented.
- No server chat history persistence or account/order/payment mutation was introduced. Conversation memory and reset behavior are frontend concerns.

## Remaining acceptance checks

- [x] Root: real local guest chat using Gemini3.5Flash-Lite, current catalog and Qdrant sources; contextual follow-up and canonical prices verified on25/11/2026.
- [ ] Root/user: interactive open/close/send/retry/mobile checks when a browser surface is available.
- [x] Root: final code review and runtime/configuration evidence sync; no critical/high finding in the inspected scope.

## Runtime follow-up — 25/11/2026

- After restart, frontend5173, Identity8081, Catalog8082, Chatbot8086 and Qdrant6333 all report available. Compose validation `docker compose --env-file .env.example config --quiet` passed; an earlier automatic-review quota interruption no longer blocks that check.
- The chat default remains `gemini-3.8-flash`. For3.x the generation config now uses `thinkingLevel=LOW`;3.8 does not support `minimal`. Four focused Gemini client tests passed after this adjustment. Root's final focused ChatService/Gemini verification is tracked separately from the independent46-test aggregate above.
- Real Gemini3.8 generation still returnedHTTP503/high demand at08:41, including a direct host-network request. Successful real generation, grounded response and contextual follow-up remain externally blocked. Do not infer a key error or record full real chat E2E as passed.
- Browser inventory remains empty. Widget open/close/send/retry/mobile interaction is still unverified by automation; the limit is explicit rather than treated as successful visual evidence.

## Sửa phản hồi khi Gemini quá tải (25/11/2026)

Bổ sung HTTP200 dự phòng có thông báo rõ AI đang tạm bận, lấy thẻ món/giá từ Catalog thật. Kiểm thử toàn module48/48 đạt sau khi bổ sung dự phòng và lọc đồ uống; sau đó12/12 kiểm thử trọng tâm ChatService/ChatCatalogClient/ChatHttp đạt cho sửa giữ ràng buộc hội thoại, ngân sách mới nhất và dị ứng. Không trả nguồn RAG giả hoặc chính sách khi chưa có câu trả lời. Luồng Gemini sinh nội dung thật vẫn chưa thành công do provider503.

Runtime đã xác minh qua Vite: câu 'Gợi ý một món đồ uống' trả HTTP200, đúng một thẻ Cà Phê Sữa Đá, danh mục Cà Phê, giá khớp Catalog tại thời điểm kiểm tra. Phản hồi nói rõ AI tạm bận; đây là menu lookup dự phòng, không phải xác minh Gemini đã sinh nội dung thành công. Final review không còn lỗi high/critical ở phần dự phòng và giữ ràng buộc hội thoại.

Model switch verification: configured/default gemini-3.5-flash-lite; focused GeminiChatClientTest4/4 passed. Direct Gemini200/STOP; live guest product advice200 with two correct cards, follow-up200 with correct second-item price, live document question200 with two canonical RAG sources. This supersedes the earlier provider-blocked status; no claim is made that model3.8 recovered. Browser visual automation remains unavailable.
