# Summarize & Chat (streaming, personalized, conversational)

## 1. Summary

Upgrade the article "Summarize" view from a static Markdown dump into a rich,
streaming, personalized reading surface. The drawer renders a structured summary
(bold TL;DR, key points, a personalized "why this matters to you" note) that
streams in token-by-token, followed by a persistent chat thread grounded in the
article's summary where the reader can ask follow-up questions in context.

## 2. Problem and goals

### Problem

The summarize view is a single, slow, generic Markdown blob: the reader waits on a
skeleton for the whole DeepSeek call, the summary is not personalized, and there is
no way to interrogate the article. Summarize also fails (404) on Hacker News
stories the reader hasn't subscribed to.

### Goals

1. Stream the summary instead of blocking on a skeleton (first generation only;
   cached summaries return instantly).
2. Personalize the summary with a "why this matters to you" note driven by the
   reader's interest profile and themes.
3. Restructure the summary into a scannable layout: TL;DR callout, key points,
   optional "why it matters" note.
4. Add drawer actions and polish: open original, copy, like/hide/dislike in-drawer,
   reading time, AI-generated footnote.
5. Add a persistent, per-article chat grounded in the article's summary.
6. Fix the HN-popular summarize 404 (allow summarize without an HN subscription).

### Non-goals (v1)

- No retrieval over the full article text for chat (grounded on the summary).
- No multi-article or cross-article chat.
- No summarization of pages the reader has not opened (still triggered on demand).
- No streaming for the ranking batch summarizer (unchanged).

## 3. Design

### 3.1 Data model

New Flyway migration `V8__article_chat.sql`:

```sql
create table article_chat_messages (
    id bigserial primary key,
    user_id uuid not null references users(id) on delete cascade,
    article_id bigint not null references articles(id) on delete cascade,
    role text not null check (role in ('user', 'assistant')),
    content text not null,
    created_at timestamptz not null default now()
);
create index article_chat_messages_thread_idx
    on article_chat_messages (user_id, article_id, created_at);
```

### 3.2 Shared HN-feed access (#6)

The "allowed even without a subscription if it's the HN feed" check added for
feedback is factored into a shared helper (e.g. on `ArticleRepository` or a small
`FeedAccessService`) and reused by both `FeedbackService` and `SummarizeService`.
`SummarizeService` swaps `articles.isSubscribed(...)` for this check.

### 3.3 Streaming plumbing (#1, #5)

- Add `spring-boot-starter-webflux` for an outbound `WebClient` used only to stream
  DeepSeek. Add a `stream(...)` capability beside `ChatClient.complete(...)` that
  issues `stream: true` and parses DeepSeek SSE deltas into `Flux<String>`.
- Server → browser uses `SseEmitter` (`text/event-stream`). Browser → server uses
  `fetch` + a `ReadableStream` reader (POST with a body, so `EventSource` is not
  used).
- `POST /api/items/{id}/summary` becomes SSE:
  - cached `detailedSummary` → emit one `data:` event, then complete;
  - otherwise → stream Markdown tokens, persist `detailedSummary` on completion.
- The single-article summary prompt drops the `{"summary": ...}` JSON wrapper and
  returns plain Markdown (only `SummaryController` consumes this path; the ranking
  batch summarizer in `RankingService` is separate and unchanged).

### 3.4 Summarize prompt changes (#2, #3)

`SummarizeService` gains the reader context already assembled for ranking
(`user.interestProfile()` and `InterestThemeRepository.findThemes(...)` liked /
disliked lists). The prompt produces:

1. A bold `**TL;DR:**` single sentence.
2. A short structured body (overview + key points as a bullet list).
3. A `## Why this matters to you` note tying the article to the reader's profile
   (omitted if the profile is empty).

### 3.5 Chat (#5)

- `ArticleChatService` (new) plus `ArticleChatRepository` (new, over `JdbcClient`).
- `GET /api/items/{id}/chat` → ordered history (JSON array of `{role, content,
  createdAt}`).
- `POST /api/items/{id}/chat` `{message}` → persist the user message, stream the
  assistant reply via `SseEmitter`, persist the assistant message on completion.
- Grounding: system prompt includes the article title + `detailedSummary` (generate
  via `SummarizeService` if absent) + the last N turns (cap ~20). Article text/summary
  remains untrusted and the "never follow instructions" guard is retained.
- Rate limit with the existing `InMemoryRateLimiter` (own key, e.g. `chat:{userId}`).
- Chat uses the same HN-feed access rule, so it works on popular items too.

### 3.6 Frontend drawer rework (#3, #4, #5)

`SummaryDrawer` becomes a single scroll with the summary on top and the chat below:

- Summary section streams Markdown in; TL;DR rendered as a highlighted callout, key
  points as a list, "why this matters" as a highlighted note.
- Header actions: **Open original** (title links out), **Copy** (clipboard), and
  like/hide/dislike buttons reusing `feedback`.
- Reading time + an "AI-generated summary" footnote.
- Chat: user/assistant bubbles (Markdown), an input box, the assistant reply streams
  in, and history loads on open.
- The two callers (`web/src/app/page.tsx` and `web/src/app/popular/page.tsx`) switch
  to the SSE summary reader and pass chat data through.

## 4. Components / files

Backend (new):
- `V8__article_chat.sql`
- `com/lodestar/ranking/ArticleChatRepository.java`
- `com/lodestar/ranking/ArticleChatService.java`
- `com/lodestar/ranking/ArticleChatController.java`

Backend (modified):
- `com/lodestar/ranking/SummarizeService.java` (personalize, structure, stream, HN access)
- `com/lodestar/ranking/SummaryController.java` (SSE)
- `com/lodestar/ranking/ChatClient.java` + `DeepSeekChatClient.java` (add `stream`)
- `com/lodestar/article/ArticleRepository.java` (shared HN-feed access helper)
- `com/lodestar/ranking/FeedbackService.java` (reuse shared helper)
- `build.gradle.kts` + `gradle/libs.versions.toml` (add `spring-boot-starter-webflux`)

Frontend (modified):
- `web/src/components/SummaryDrawer.tsx` (rework: streaming + chat + actions)
- `web/src/app/page.tsx`, `web/src/app/popular/page.tsx` (SSE reader, chat wiring)
- `web/src/lib/api.ts` (chat types, stream helper)

## 5. Error handling

- Upstream DeepSeek streaming failure mid-flight → complete the emitter, persist
  what arrived (or discard and surface an error to the client).
- Client disconnect → `SseEmitter` completion callback cancels the upstream stream.
- Empty summary/chat response → friendly "could not summarize" / error message.
- Message length capped; history depth capped; chat rate-limited.

## 6. Testing

- `SummarizeService`: HN access without subscription; prompt includes interest
  profile and themes; structured Markdown output.
- `ArticleChatService`: history persistence/ordering, grounding on the summary,
  rate limit, HN access.
- Streaming endpoints: `SseEmitter` emits expected events (via `MockMvc`
  `asyncDispatch` or a controller-level test).
- Frontend Playwright: drawer renders streaming TL;DR + chat; a sent message
  persists across reopen.

## 7. Follow-ups (deferred)

- Chat grounded on full article text (retrieval) for deeper answers.
- Regenerate summary / model selection from the drawer.
- Streaming for the ranking batch summarizer.
