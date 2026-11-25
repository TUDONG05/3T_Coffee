# User AI Chatbot Implementation Plan

Status: implementation and independent regression complete; real Gemini chat-generation smoke blocked by provider availability (2026-11-25).

Goal: guest and authenticated shoppers open a bottom-right floating chat bubble, ask multiple-turn questions, get Vietnamese grounded product advice and RAG answers with verified sources/product cards.
Stack: React/TypeScript/Ant Design; Spring Boot chatbot-service8086; current Gemini REST and Qdrant document knowledge. New branch feature/user-ai-chatbot based on merged RAG.

## User behavior
- Bubble visible on storefront/account/order pages, hidden on /admin routes. Compact red3T Coffee widget, responsive on mobile, keyboard accessible, clear close/open/send/new-conversation controls.
- Text transcript survives route changes in React memory, resets on auth generation/account change; no persistent browser storage or server DB chat history in this scope.
- Send button/Enter sends, Shift+Enter newline, composition-safe input. One in-flight turn, loading, safe error retry, no duplicate successful turns. Plain-text assistant output; verified internal product links and expandable source excerpts only.
- Guest and signed-in users both supported (explicit user selection). No account/order/payment mutation tools.

## API contract
POST /api/chat/messages public JSON {message:string,history:[{role:'user'|'assistant',content:string}]}
message 1..2000chars; history <=12messages, content1..2000 each, total <=12000 chars; enforce complete alternating user/assistant pairs.
Response {answer:string,sources:[{documentId:number,title:string,filename:string,chunkIndex:number,text:string}],products:[{id:number,name:string,price:number,imageUrl:string|null,description:string|null}],warnings:string[]}
Sources/products must be subset of backend retrieved candidates; no invented IDs/cards. text source excerpt <=500chars; max3 sources and3 products. answer <=6000chars. Error {detail:string}, statuses400/429/503 sanitized. Public API has bounded per-IP request rate10/minute, global concurrent4 and bounded limiter storage; never trust user-supplied forwarded headers.

## Grounding/generation
- Search compatible READY knowledge via KnowledgeService.search with current+recent user question, top3 source chunks, no admin download endpoint exposure.
- Catalog HTTP GET /api/products?size=100 reads real available product info; bounded size/response timeout; rank candidates using current+recent question, maximum16 products in context.
- Gemini generation client model configurable GEMINI_CHAT_MODEL default gemini-3.8-flash. Real generateContent on the former2.5 default returned404 despite metadata availability; provider recommended3.8. generateContent has systemInstruction, bounded user/model history and context, low temperature, JSON response schema {answer,sourceIds,productIds}.
- Separate untrusted document/catalog/history context from instructions, no tools or external actions. Prefer clear missing-info responses to invented policies/prices. Server registry validates cited IDs, uses canonical source and product values in response.
- If one context provider fails, remaining data can answer with a nontechnical warning; no false source availability. If Gemini unavailable/empty/safety blocked return actionable503, preserve question to retry.
- Existing admin knowledge endpoints remain ADMIN-only, existing reserved routes403. Gemini secrets remain server-side.

## Ownership/tasks
1. Root: chat generation gateway/client in rag package, API client timeout/error mapping, application/env/Compose/gateway/script config, direct Gemini client tests and real runtime smoke.
2. Backend worker: chat package DTO/service/controller/catalog client/rate/concurrency guard, SecurityConfig public chat path, tests with fake generation/catalog/knowledge boundaries. Follow gateway contract supplied by root. Do not edit root rag gateway files or knowledge lifecycle.
3. UI worker: ChatWidget.tsx+CSS, chat transcript helper/tests if needed, App integration and Vite /api/chat proxy. No api.ts edits.
4. Tester/reviewer: independent tests, full regression for chatbot knowledge and frontend, prompt/output boundary review; docs/journal sync.

## Verification
- Client HTTP tests system role/history/schema and canonical IDs; malformed/blocked/missing key response sanitization.
- Chat HTTP tests anonymous success, bad body/history rejected, rate/inflight limits before paid calls, outage paths, READY-only grounding, no unknown IDs.
- UI tests history bounds, auth reset/stale response protection and failed question retry; build+all existing frontend tests.
- Real local smoke guest chat -> grounded product advice -> contextual followup; Qdrant-derived sources; admin API remains401/403; no private keys in commits. Browser verify if available, otherwise state limitation explicitly.

## Delivery sync-back

- [x] Gemini generation gateway/client, bounded structured output and canonical candidate IDs.
- [x] Public chat API, validation, 64 KiB body cap, rate/concurrency guard, Catalog/RAG context and sanitized failures.
- [x] Floating storefront widget, multi-turn transcript, new conversation, per-auth isolation, retry and responsive UI.
- [x] Vite/API/Nginx chat timeout150s, local model config and explicit trusted-proxy client address resolution.
- [x] Feature guide and README entry; public READY-corpus assumption, no server chat history, catalog scope and rollback documented.
- [x] Independent full backend regression suite including existing RAG and live Qdrant:46 tests passed.
- [x] Main runtime restart: frontend5173,Identity8081,Catalog8082,Chatbot8086,Qdrant6333 UP; Compose configuration validation passed.
- [ ] Real Gemini chat smoke with product advice, follow-up and RAG sources; currently blocked by provider503.
- [x] Final review has no critical/high finding; browser automation unavailable explicitly recorded and evidence synced.

Evidence: frontend build and76/76 tests passed; independent full backend46/46 tests passed, including realQdrant, existingRAG regression and bounded provider retry. Public chat route exists in the restarted runtime. Frontend5173,Identity8081,Catalog8082,Chatbot8086,Qdrant6333 allUP and Compose config validation passed. The former2.5 model returned404 with provider guidance to use3.8; defaults/local configuration now use3.8. Real calls to3.8,3.1FlashLite andFlashLatest returned503 high demand; direct host request at08:41 on25/11/2026 still returned503. No successful real chat-generation response or full chat E2E is claimed. Existing key had previously succeeded for embedding; current chat failure is provider availability, not a confirmed key error. Browser inventory is empty, so widget interaction automation is unavailable. Final reviewer reported no critical/high issue in the inspected scope.

Client has one bounded retry for provider502/503/504 or transport failures (20-second request attempts, total under45seconds). Model3.x uses `thinkingLevel=LOW`, not unsupported3.8 `minimal`; focused Gemini client4/4 tests passed after the configuration change. Final focused ChatService/Gemini run is being checked separately from the46-test aggregate. Keep real generation/follow-up/RAG-source smoke open until the provider successfully returns a valid response.

### Scope and compatibility

Guest and authenticated access was explicitly selected by the user. READY admin-uploaded knowledge is treated as curated public customer information; guests can receive short source excerpts. No separate publication review workflow, private per-user retrieval, persisted chat history or mutating tools in this scope. API extension is additive; existing ADMIN-only document APIs and stored documents/vectors remain unchanged. Rollback removes widget/chat endpoint/config, retains the RAG data and pipeline.

### Review-driven mitigations

- Chat body cap is separate from document multipart cap; bounded history validated before paid calls.
- Public requests use `auth:false`; widget independently rejects stale replies after account/session or conversation changes.
- Known product names/prices are included in bounded follow-up history, preserving references such as “món thứ hai”.
- Rate limiter releases concurrency permits on every exit; configured proxy identity is verified before accepting `X-Real-IP`.
- Responses use only retrieved candidate IDs/cards, fixed internal product links and plain text. RAG/Catalog failures produce warnings rather than fabricated availability.

## Điều chỉnh sau kiểm tra thực tế ngày 25/11/2026

Gemini tiếp tục trả HTTP503. Bổ sung phản hồi dự phòng minh bạch HTTP200 để khách vẫn xem gợi ý món từ dữ liệu Catalog thực tế; không giả thành câu trả lời Gemini, không bịa thông tin thiếu hoặc gắn nguồn không được dùng. Kiểm thử bao phủ giá/ID chuẩn, giới hạn ngân sách và trường hợp không có căn cứ. Luồng sinh AI thực tế vẫn phụ thuộc tình trạng Gemini.

## Hoàn tất kiểm tra provider sau khi đổi model (25/11/2026)

Người dùng chọn Gemini3.5Flash-Lite. Đã đổi local/default/Compose/example, kiểm thử client4/4 đạt. Smoke thực tế qua frontendproxy thành công: tư vấn sản phẩm đúnggiá, hỏi tiếp giữngữcảnh, hỏi tài liệu trả2nguồnRAG. Các lượt trảHTTP200 bằngGemini thật, không fallback. Kiểm tra provider vốn chờ ở các giai đoạn trước nay đã đạt; browser automation vẫn chưa có công cụ khả dụng.
