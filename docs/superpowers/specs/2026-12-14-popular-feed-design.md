# Popular Feed (Hacker News best stories)

## 1. Summary

Add a "Popular" tab alongside "Stream" showing Hacker News **best stories** — an
external discovery feed of popular articles, ranked by HN score, independent of the
reader's personal preferences. It is the single-user fallback for popularity; a
future multi-user cross-likes ranking can layer on top.

## 2. Problem and goals

### Problem

The app only has a personalized stream. There is no way to see "what's popular /
trending" broadly, which is valuable for discovery — content the reader would not
otherwise be shown.

### Goals

- A `GET /api/popular` endpoint returning HN best stories.
- A `/popular` page + header tab rendering those stories with score and comment counts.
- Cached, non-rate-limited, failure-tolerant.

### Non-goals (v1)

- No multi-user popularity aggregation (future).
- No like/summarize on external HN items (they are not in our DB).
- No per-article full-text fetch.

## 3. Design

### 3.1 Data source

Hacker News Firebase API (public, no key):
- `https://hacker-news.firebaseio.com/v0/beststories.json` → ordered story IDs.
- `https://hacker-news.firebaseio.com/v0/item/{id}.json` → `{title, url, score,
  descendants, time, by}`.

### 3.2 Service

`HackerNewsService` (new):
1. Fetch `beststories.json` via `SafeHttpClient`.
2. Take the first 30 IDs.
3. Fetch each item in parallel (virtual threads, like `DiscoveryService.validate`).
4. Keep only stories with a non-blank, `http(s)` `url` (skip "Ask HN"/text posts).
5. Build `PopularItem(title, url, score, comments, domain, submittedAt)`; `domain`
   derived from the URL host; `comments` = `descendants`.
6. Cache the result in memory with a 5-minute TTL (thread-safe). On any failure,
   return the last cached list (or empty if none).

### 3.3 Endpoint

`PopularController` (new): `GET /api/popular` → `List<PopularItem>`.

### 3.4 Frontend

- Header nav adds a **Popular** link (`/popular`), active-state like the others.
- `web/src/app/popular/page.tsx` (new, client) fetches `/api/popular` and renders
  cards: title (external link), domain, `▲ score`, `💬 comments`, relative time —
  reusing the zinc theme + mono kickers.

## 4. Components / files

- `backend/src/main/java/com/lodestar/popular/HackerNewsService.java` (new)
- `backend/src/main/java/com/lodestar/popular/PopularController.java` (new)
- `backend/src/main/java/com/lodestar/popular/PopularItem.java` (new record)
- `backend/src/test/java/com/lodestar/popular/PopularApiTest.java` (new)
- `web/src/app/popular/page.tsx` (new)
- `web/src/components/Header.tsx` (add Popular link)
- `web/src/lib/api.ts` (add `PopularItem` type)

## 5. Error handling

- HN API failure / invalid JSON → return cached list or empty (never 500).
- Non-`url` items are skipped.

## 6. Testing

- `PopularApiTest` (fake `SafeHttpClient` or a stubbed service): returns stories
  with url/score/comments, filters url-less items, respects cache, tolerates failure.
- Frontend e2e: `popular.spec.ts` mocks `/api/popular` and asserts cards render.

## 7. Follow-ups (deferred)

- Multi-user popularity aggregation (cross-user likes).
- Cache TTL / count configuration.
