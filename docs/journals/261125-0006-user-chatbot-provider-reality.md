# The chatbot passed tests before Gemini would answer

**Date**: 2026-11-25 00:06 Asia/Saigon  
**Severity**: Medium  
**Component**: Public AI chat, Gemini generation, gateway rate limiting  
**Status**: Ongoing — provider-backed conversation acceptance pending

## What Happened

The storefront now has a bottom-right chat widget for guests and signed-in users. It keeps a multi-turn transcript in memory, resets on account changes, and ignores late replies after a reset. Backend replies use READY knowledge documents and canonical Catalog products; admin document APIs remain protected.

The first real generation request failed. Model discovery listed `gemini-2.5-flash`, but `generateContent` returned **404**: the model was no longer available to new users and recommended `gemini-3.8-flash`. Calls to newer models then returned **503**, including “currently experiencing high demand.” A configured key and working embeddings did not prove that chat generation worked.

## The Brutal Truth

The frustrating part is the false confidence: green mocks and a model in a discovery response look reassuring while the customer still receives no answer. We caught this before calling the feature fully verified, but the provider check should have happened before choosing the default.

## Technical Details

- Frontend build and **76 tests** passed.
- Independent backend regression passed **45 tests**, including real Qdrant. A subsequent generation-client suite passed **4 tests**, adding bounded transient-error retry; the final aggregate run was still pending when this entry was written.
- Review found that `getRemoteAddr()` would give every shopper the Nginx container’s identity: the entire shop would share ten requests per minute. `ChatClientAddress` now accepts `X-Real-IP` only from an explicitly trusted, DNS-resolved proxy; spoofed direct headers are ignored.
- `GeminiChatClient` now defaults to `gemini-3.8-flash` and retries a transient failure once, using twenty-second attempt deadlines and a 750 ms delay.

## Decisions and Lessons

We kept ephemeral transcripts instead of introducing chat-history tables or browser persistence. Canonical cards and source IDs were chosen over model-generated URLs and product data. We rejected fabricated offline AI success: an unavailable provider remains a visible retryable error.

Treat model discovery as a hint, not an availability test. Test the exact generation endpoint and response schema early. Test deployment topology too; localhost hides proxy identity mistakes. READY admin uploads are public chatbot material and must be curated accordingly.

## Next Steps

Root owns the final aggregate test and runtime restart before handoff. Repeat a real product recommendation and contextual follow-up when Gemini serves requests; compare quoted prices with Catalog cards. Keep provider-backed acceptance open until that succeeds. Interactive browser verification also remains pending because no browser surface is connected.
