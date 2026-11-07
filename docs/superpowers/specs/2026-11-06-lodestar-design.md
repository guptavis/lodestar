# Lodestar — AI-Curated RSS Reader

**Status:** Draft for review
**Date:** 2026-11-06
**Owner:** Vishal Gupta

## 1. Summary

Lodestar is a personal web application that turns a user's RSS subscriptions into a ranked, AI-curated reading stream. The user describes their interests in free text; the system ingests subscribed feeds, embeds every new article locally, retrieves candidates that match the user's taste with pgvector, and uses DeepSeek to score, explain, and summarize the best candidates. A ranked stream shows the results, and like/hide feedback gradually tunes what the user sees. Feed discovery, where the AI proposes new feeds based on the interest profile, arrives in Phase 2.

The product is personal first but uses a multi-user data model from day one. It is self-hosted, has no MCP dependency, and does not send the user's full reading history to an LLM provider.

## 2. Problem and goals

### Problem

RSS remains the best way to follow independent blogs, changelogs, security advisories, and niche sources, but a heavy subscription list produces more articles than a person can triage. Existing readers show everything chronologically or apply simple keyword rules. Choosing which items matter requires understanding both the user's interests and the article's content.

### Goals

- Let a user express interests in free text and edit them at any time.
- Ingest 20–100 feeds and 1,000–3,000 new items per day reliably.
- Rank new articles by local embedding similarity, use DeepSeek to score, explain, and summarize the best candidates, and show them in a ranked stream.
- Keep embeddings local and send only a bounded number of candidate articles to DeepSeek.
- Support like/hide feedback that improves ranking over time.
- Phase 2: discover and validate relevant feeds from the interest profile.
- Be self-hostable with Docker Compose and operable by one person.
- Use a schema and auth model that can support multiple users later.

### Non-goals for v1

- MCP server or any agent-facing protocol.
- Email digests, push notifications, or scheduled reports.
- Non-RSS sources (web scraping without a feed, social APIs, newsletters).
- Mobile apps, social features, comments, or sharing.
- Full-text keyword search across the archive.
- Cross-feed story deduplication (same story in multiple feeds).
- Read/unread tracking.

### Success criteria

- A new user can log in, save interests, add five feeds, and see ranked items within 30 minutes.
- In a manual evaluation of 50 ranked items, at least 80% of the items in the top 10 are judged relevant.
- Feed poll success rate is at least 95% over a week.
- Stream reads have p95 latency under 300 ms.
- DeepSeek API cost stays under $5/month at personal scale.
- The SSRF test suite confirms that private, loopback, and link-local targets can never be fetched.

## 3. User experience

### Onboarding

1. User signs in with Google.
2. User writes a free-text interest profile, for example: "distributed systems, Java and JVM internals, database storage engines, developer tooling, early-stage startups."
3. The profile is embedded immediately and becomes the user's initial taste vector.
4. User adds feeds manually by URL, or waits for Phase 2 discovery.

### Ranked stream (home)

- Cards sorted by relevance, then recency.
- Each card shows title, source, publish date, relevance score, a two-sentence AI summary, a one-line reason connected to the interest profile, like/hide buttons (Phase 3; Phase 1 renders the stream without feedback controls), and a link to the original article.
- Filters: minimum relevance, feed, and date window.
- Infinite scroll with page size 20.
- Hidden items disappear immediately; liked items influence the next ranking pass.

### Feeds

- List of subscriptions with feed title, URL, last polled time, last error, and a failing badge after five consecutive failures.
- Manual add by URL. The URL is validated and parsed before the subscription is created.
- Unsubscribe removes the subscription; the shared feed row remains if other users subscribe to it.

### Discovery (Phase 2)

- "Find feeds for my interests" calls DeepSeek for candidate feeds.
- Candidates are validated by fetching and parsing them.
- Results show title, URL, reason, validation status, and up to three recent item titles.
- User subscribes with one click; already-subscribed feeds are filtered out.

### Profile and settings

- Interest text is required, 10–2,000 characters.
- Edit interest text; saving triggers re-embedding, a profile version increment, and a rescore. The stream shows a rescoring state and refills over subsequent scoring cycles as current-version scores arrive.
- Log out.
- No password, password reset, or email verification flows.

## 4. Architecture

### Overview

```
┌──────────────┐        ┌──────────────────────────────────────┐
│  Next.js web │───────▶│  Spring Boot API (modular monolith)  │
└──────────────┘        │  auth | feeds | ingestion            │
                        │  enrichment | ranking | discovery    │
                        └───────┬───────────────┬──────────────┘
                                │               │
                     ┌──────────▼─────┐   ┌─────▼──────────┐
                     │ Postgres 16 +  │   │ Ollama         │
                     │ pgvector       │   │ nomic-embed    │
                     └────────────────┘   └────────────────┘
                                │
                     ┌──────────▼─────────┐
                     │ DeepSeek chat API  │
                     │ deepseek-flash     │
                     └────────────────────┘
```

### Components

- **web (Next.js, TypeScript, Tailwind):** authentication redirects, onboarding, ranked stream, feeds, discovery, profile settings. Proxies `/api/*` to the backend via Next.js rewrites so browser cookies stay same-origin.
- **api (Spring Boot 3, Java 21, Maven):** Google OAuth session handling, REST API, feed validation, ingestion orchestration, job workers, ranking, discovery.
- **ingestion:** hourly polling, conditional GET, ROME parsing, GUID normalization, dedupe/upsert, per-feed error recording, SSRF-safe fetching.
- **enrichment:** Ollama embeddings for new articles, full-page extraction for candidates, DeepSeek reranking and summarization.
- **ranking:** taste-vector computation, pgvector candidate retrieval, score storage, stream queries.
- **discovery (Phase 2):** DeepSeek candidate generation and validation.
- **jobs:** Postgres-backed queue with `FOR UPDATE SKIP LOCKED`; workers claim, retry, and record failures. No external message broker at this scale.

### Key technology choices

- Spring JDBC (`JdbcClient`) with explicit SQL instead of JPA, because pgvector queries, upserts, and job claiming are SQL-centric.
- Spring `RestClient` with Jackson for the OpenAI-compatible DeepSeek chat client and the Ollama embedding client, behind small interfaces so tests can substitute fakes.
- Flyway for schema migrations.
- ROME for RSS/Atom parsing, Jsoup plus Readability4J for full-page text extraction.
- Postgres 16 with pgvector; HNSW index for cosine similarity.
- Ollama with `nomic-embed-text-v1.5` producing 768-dimensional vectors.
- DeepSeek `deepseek-flash` for chat, with thinking disabled for scoring calls.

## 5. Data model

All timestamps are `TIMESTAMPTZ`. IDs for users are UUIDs; content IDs are `BIGSERIAL`. The first Flyway migration enables the `vector` extension; changing the embedding model requires a migration to the new vector dimension and a full re-embedding.

### `users`

| Column | Type | Notes |
|---|---|---|
| `id` | UUID PK | |
| `provider` | TEXT NOT NULL | `google` |
| `provider_subject` | TEXT NOT NULL | Google `sub`; never email |
| `email` | TEXT | display/contact only |
| `name` | TEXT | display |
| `interest_profile` | TEXT | free-text interests |
| `profile_version` | INT NOT NULL DEFAULT 1 | incremented on profile edit |
| `profile_embedding` | `vector(768)` | embedding of interest profile |
| `taste_vector` | `vector(768)` | blended profile + feedback |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | |

Constraint: `UNIQUE(provider, provider_subject)`.

### `feeds`

| Column | Type | Notes |
|---|---|---|
| `id` | BIGSERIAL PK | |
| `feed_url` | TEXT NOT NULL UNIQUE | canonical feed URL |
| `site_url` | TEXT | homepage |
| `title` | TEXT | feed title |
| `description` | TEXT | feed description |
| `last_polled_at` | TIMESTAMPTZ | |
| `last_error` | TEXT | null when the last poll succeeded |
| `consecutive_failures` | INT NOT NULL DEFAULT 0 | reset to 0 on success; UI flags at 5 |
| `etag` | TEXT | HTTP conditional GET |
| `last_modified` | TEXT | HTTP conditional GET |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | |

### `subscriptions`

| Column | Type | Notes |
|---|---|---|
| `user_id` | UUID FK → users ON DELETE CASCADE | |
| `feed_id` | BIGINT FK → feeds ON DELETE CASCADE | |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | |

Primary key `(user_id, feed_id)`; index on `feed_id`.

### `articles`

| Column | Type | Notes |
|---|---|---|
| `id` | BIGSERIAL PK | |
| `feed_id` | BIGINT NOT NULL FK → feeds ON DELETE CASCADE | |
| `guid` | TEXT NOT NULL | normalized identity |
| `title` | TEXT NOT NULL | non-null, empty string if absent |
| `link` | TEXT | article URL |
| `summary` | TEXT | feed-provided summary, HTML stripped on read |
| `content` | TEXT | feed-provided content |
| `full_content` | TEXT | extracted page text cache |
| `full_content_fetched_at` | TIMESTAMPTZ | |
| `published_at` | TIMESTAMPTZ | nullable |
| `fetched_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | |
| `embedding` | `vector(768)` | null until embedded |
| `embedding_model` | TEXT | e.g. `nomic-embed-text-v1.5` |
| `embedded_at` | TIMESTAMPTZ | |

Constraints and indexes:

- `UNIQUE(feed_id, guid)`.
- `INDEX(feed_id, published_at DESC)`.
- `INDEX(published_at DESC)`.
- HNSW index on `embedding` using `vector_cosine_ops`.

GUID fallback chain: feed-provided GUID or Atom ID if non-blank; else entry link; else SHA-256 of `title|published_at|author`. The normalizer guarantees a stable, non-blank key.

### `article_scores`

| Column | Type | Notes |
|---|---|---|
| `user_id` | UUID FK → users ON DELETE CASCADE | |
| `article_id` | BIGINT FK → articles ON DELETE CASCADE | |
| `relevance` | SMALLINT NOT NULL CHECK 0–100 | |
| `summary` | TEXT | two-sentence AI summary |
| `reason` | TEXT | one-sentence relevance reason |
| `model` | TEXT | DeepSeek model ID |
| `profile_version` | INT NOT NULL | score tied to profile version |
| `scored_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | |

Primary key `(user_id, article_id)`; index `(user_id, relevance DESC, scored_at DESC)`.

### `feedback`

| Column | Type | Notes |
|---|---|---|
| `user_id` | UUID FK → users ON DELETE CASCADE | |
| `article_id` | BIGINT FK → articles ON DELETE CASCADE | |
| `action` | TEXT NOT NULL CHECK IN ('like','hide') | one current action |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | |

Primary key `(user_id, article_id)`. Removing feedback deletes the row.

### `jobs`

| Column | Type | Notes |
|---|---|---|
| `id` | BIGSERIAL PK | |
| `type` | TEXT NOT NULL | `poll_feed`, `embed_articles`, `score_user_articles`, `recompute_taste` |
| `payload` | JSONB NOT NULL | job-specific |
| `status` | TEXT NOT NULL DEFAULT 'pending' | pending/running/done/failed |
| `attempts` | INT NOT NULL DEFAULT 0 | |
| `run_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | |
| `locked_at` | TIMESTAMPTZ | |
| `locked_by` | TEXT | worker ID |
| `last_error` | TEXT | |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | |

Index `(status, run_at)`.

### Retention

- Articles older than 90 days (by `published_at`, falling back to `fetched_at`) are deleted nightly; scores and feedback cascade.
- Completed/failed jobs older than 7 days are deleted.
- Retention is configurable.

## 6. Ranking pipeline

### 6.1 Ingest (hourly, configurable)

1. Poll feeds with bounded concurrency (four virtual threads).
2. Poll each feed with conditional GET (`If-None-Match`, `If-Modified-Since`).
3. On `304`, record `last_polled_at`, reset `consecutive_failures`, and null the error; stop.
4. Fetch with 10-second connect/read timeouts and a 2 MB cap.
5. Parse with ROME. Reject non-feed responses.
6. Normalize each entry: GUID, title, link, summary, content, published date. Strip scripts and unsafe HTML when text is needed.
7. Upsert by `(feed_id, guid)`. New rows get no embedding. If title/summary/content changed, clear `embedding` and enqueue re-embedding.
8. Enqueue `embed_articles` for rows without an embedding.
9. Record `last_polled_at`, `etag`, `last_modified`, and `last_error`; reset `consecutive_failures` on success and increment it on failure.

Per-feed failures do not abort the run. A feed with `consecutive_failures >= 5` is flagged in the UI but remains subscribed.

### 6.2 Embed

- Batch up to 32 articles per Ollama request.
- Embedding text: title followed by `content` when present, otherwise `summary`, truncated to approximately 2,000 tokens.
- Store the 768-dimensional vector, model name, and timestamp.
- Retry a failed batch up to three times with exponential backoff; leave the embedding null on final failure so a later run retries.

### 6.3 Taste vector

- On profile save: embed the profile text into `profile_embedding`.
- Feedback affinity: `mean(vectors of liked articles) - mean(vectors of hidden articles)`, computed over the user's existing feedback and embeddings.
- `taste_vector = normalize(0.7 * profile_embedding + 0.3 * affinity)`.
- With no feedback, `taste_vector = profile_embedding`.
- `recompute_taste` is enqueued after profile edits and feedback changes.

### 6.4 Candidate retrieval

For a user, select from articles joined to their subscriptions where:

- `published_at > now() - 7 days` (configurable),
- `embedding IS NOT NULL`,
- the user has no current-version score for the article,
- the user has not hidden the article.

Order by cosine distance to `taste_vector`, limit 20 (configurable). If the user has no taste vector, fall back to the 20 most recent eligible articles.

### 6.5 Extract full content

For each candidate without `full_content`:

- Fetch the article link with the SSRF guard, 10-second timeouts, 2 MB cap, and at most five redirects.
- Extract readable text with Readability4J; fall back to Jsoup body text; fall back to the feed's `content` if both fail.
- Cache successful extractions in `full_content`.

Extraction is best-effort. Failures do not block scoring.

### 6.6 Rerank and summarize

- Send candidates to DeepSeek in batches of 20.
- Prompt contains: interest profile, up to five recent liked items, up to five recent hidden items, and candidate metadata plus text truncated to approximately 1,500 tokens per item.
- DeepSeek returns JSON array entries: `article_id`, `relevance` (0–100), `reason` (one sentence), `summary` (two sentences).
- Thinking mode is disabled; temperature is 0.2; output is validated against a JSON schema.
- On invalid output, retry once; on repeated failure, leave the candidates unscored for a later run.
- Upsert `article_scores` with the current `profile_version`, model ID, and timestamp.

### 6.7 Stream query

Read scores where `profile_version` equals the user's current version, `relevance >= 40` (configurable), and the article is not hidden. Join articles and feeds, order by relevance then publish date, and paginate 20 at a time. Cache nothing initially; the query is indexed.

### 6.8 Feedback

- `like` or `hide` upserts `feedback`.
- `none` deletes the row.
- Hidden articles disappear from the stream immediately.
- Feedback enqueues `recompute_taste` and `score_user_articles`; subsequent scoring passes use the new taste vector.
- Existing scores remain until replaced; only current-version scores are shown. Feedback influences new candidates and future passes, not already-scored items; a full retroactive rescore is out of scope.

### 6.9 Scheduling and limits

- Feed polling: every 60 minutes; also on startup when `last_polled_at` is null or older than the interval.
- Adding a feed enqueues an immediate `poll_feed` job so new subscribers do not wait for the next hourly cycle.
- Job workers: poll the queue every 5 seconds, run jobs on virtual threads, and retry failures with exponential backoff. Jobs still `running` with `locked_at` older than 15 minutes are returned to `pending`.
- Scoring dispatcher: every 10 minutes enqueues one `score_user_articles` job per user if none is pending and the user has unscored candidates.
- Limits per user: at most 20 candidates per scoring run, 25 scored articles per hour, and 500 per day (all configurable). The hourly allowance spreads the daily budget across the day; when the daily cap is reached, scoring pauses until the next UTC day while existing scores keep serving the stream.
- Profile edits enqueue an immediate scoring pass over recent candidates.

## 7. Feed discovery (Phase 2)

- `POST /api/discovery` is rate-limited to one run per user per 10 minutes.
- DeepSeek receives the interest profile and existing subscriptions and proposes 15 candidate feeds with title, feed URL, site URL, and a one-line reason.
- The backend validates each candidate:
  - URL is HTTP(S) and passes the SSRF guard.
  - The response parses as RSS/Atom via ROME.
  - It has at least one item; feeds with no items in the last 12 months are flagged stale.
  - It is not already subscribed or duplicated within the result set.
- Candidates are returned ephemerally with validation status and up to three recent item titles. Nothing is persisted until the user subscribes.
- Subscribing calls the same validated feed-add path as manual entry (`POST /api/feeds` with the candidate URL).
- Invalid candidates are shown with a reason so the user understands why they cannot be added.

## 8. API

All endpoints are under `/api` unless noted. Errors use RFC 7807 `application/problem+json`.

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/me` | current user and onboarding status |
| PUT | `/api/profile` | save interest profile; triggers re-embedding and rescore |
| GET | `/api/feeds` | subscriptions with feed health |
| POST | `/api/feeds` | validate URL and create feed + subscription |
| DELETE | `/api/feeds/{feedId}/subscription` | unsubscribe |
| POST | `/api/discovery` | Phase 2: discover candidate feeds |
| GET | `/api/items` | ranked stream: `minScore`, `feedId`, `since`, `page`, `size` |
| POST | `/api/items/{articleId}/feedback` | body `{ "action": "like" \| "hide" \| "none" }` |
| GET | `/actuator/health` | public health check |
| GET | `/oauth2/authorization/google` | start Google OAuth |
| POST | `/api/logout` | invalidate session |

Authentication failure returns `401`; authorization failure `403`; validation errors `400`; not found `404`; rate limits `429`.

## 9. Security

### Fetch safety (SSRF)

Feed validation, polling, discovery validation, and article extraction all use one guarded HTTP client:

- Only `http` and `https`.
- Resolve the hostname; reject loopback, private, link-local, multicast, unspecified, and unique-local addresses.
- Re-check every redirect target; maximum five redirects.
- 10-second connect and read timeouts; 2 MB response cap.
- Reject non-HTML/non-feed content types where appropriate.

DNS rebinding is mitigated by resolving before connecting and rejecting private results; this is best-effort and covered by tests.

### Authentication and sessions

- Google OAuth only, scopes `openid`, `email`, `profile`.
- Server-side Spring Security session; HttpOnly, Secure in production, `SameSite=Lax`.
- CSRF protection enabled; the frontend reads the `XSRF-TOKEN` cookie and sends `X-XSRF-TOKEN` on mutations.
- `dev` Spring profile provides a fixed local user and disables OAuth; it must never be active in production.
- Rate limits: discovery one per 10 minutes per user; feedback 60 per minute; feed additions 10 per hour. Limits use in-memory per-user token buckets; a multi-instance deployment would need a shared store.

### Content safety

- Feed and article text is untrusted. HTML is stripped for summaries; the UI renders text, never raw HTML.
- DeepSeek prompts delimit article content and instruct the model to ignore embedded instructions.
- Model output is validated as JSON with bounded fields; no model output is executed as code or HTML.
- Stored full article text is used only for internal ranking and summarization, not redistributed; the UI shows summaries and links to the source. Only the top candidates for a user are sent to DeepSeek; the full archive is never uploaded. The interest profile and feedback examples are also sent to DeepSeek, while embeddings and the archive remain local.

### Secrets and data

- DeepSeek, Google, and database credentials come from environment variables and are never exposed to the frontend.
- The application uses a least-privilege database role.
- Account deletion removes the user and cascades subscriptions, scores, and feedback; shared articles remain.

## 10. Frontend

- Next.js App Router, TypeScript, Tailwind CSS.
- Pages: `/login`, `/onboarding`, `/` (ranked stream), `/feeds`, `/discover` (Phase 2), `/settings`.
- Auth guard reads `/api/me`; unauthenticated users are sent to `/oauth2/authorization/google` through the backend.
- Next.js rewrites `/api/*`, `/oauth2/*`, and `/login/oauth2/*` (the OAuth callback) to the API so cookies remain same-origin and CORS is unnecessary.
- Item card: title, source, date, relevance badge, summary, reason, like/hide, external link.
- Filters and pagination encoded in query parameters for shareable URLs.
- States: empty onboarding, empty stream with guidance, loading skeletons, per-feed error badges, rate-limit and error messages.
- Feedback is optimistic in the UI and reconciles on response.
- Responsive down to mobile widths; keyboard-accessible controls; sufficient color contrast.

## 11. Operations

### Deployment

Docker Compose services:

- `postgres`: `pgvector/pgvector:pg16`, named volume, health check.
- `api`: Spring Boot image, depends on Postgres, health check.
- `web`: Next.js image, depends on API.
- `ollama`: optional CPU container for Linux hosts; on macOS, run Ollama natively because Docker does not provide GPU acceleration. The API reaches the host via `host.docker.internal`.

Flyway runs migrations on API startup. A reverse proxy (Caddy or nginx) terminates TLS in front of `web` in production so OAuth cookies can be marked `Secure`.

First-run steps: create Google OAuth credentials, set environment variables, run `docker compose up`, pull the embedding model (`ollama pull nomic-embed-text-v1.5`), sign in, save interests, and add feeds.

### Configuration

Environment variables include:

- `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`.
- `DEEPSEEK_API_KEY`, `DEEPSEEK_BASE_URL`, `DEEPSEEK_MODEL` (default `deepseek-flash`).
- `OLLAMA_BASE_URL`, `EMBEDDING_MODEL` (default `nomic-embed-text-v1.5`).
- `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `APP_BASE_URL`.
- `POLL_INTERVAL`, `RETENTION_DAYS`, `SCORE_THRESHOLD`, `CANDIDATE_LIMIT`, `HOURLY_SCORE_LIMIT`, `DAILY_SCORE_LIMIT`.
- `SESSION_COOKIE_SECURE`.
- A `.env.example` documents all values; real secrets are never committed.

### Observability

- Structured JSON logs for API requests, feed polls, job failures, DeepSeek latency, and token usage.
- Feed health (`last_polled_at`, `last_error`) surfaced in the UI.
- Job backlog, attempts, and failure reasons queryable from the `jobs` table.
- Health endpoint for the API; optional Micrometer/Prometheus metrics.
- Nightly `pg_dump` backup with a documented restore procedure.

### CI

GitHub Actions:

- Backend: Maven build, unit tests, Testcontainers integration tests.
- Frontend: lint, type check, production build.
- Optional: Docker image builds on main.

## 12. Testing

### Unit tests

- GUID fallback and entry normalization.
- SSRF guard: private, loopback, link-local, redirect, and non-HTTP cases.
- Feed validation and discovery deduplication.
- Taste-vector blending and normalization.
- DeepSeek response parsing and validation.
- Job state transitions.

### Integration tests

- Testcontainers Postgres with pgvector: migrations, upserts, job claiming with `SKIP LOCKED`, and cosine retrieval.
- WireMock feed server: conditional GET, 304, malformed XML, oversized responses, redirects.
- WireMock DeepSeek and Ollama endpoints with recorded JSON fixtures.
- MockMvc API tests using the `dev` auth profile.

### End-to-end tests

- Playwright with the `dev` profile: login → onboarding → add feed → ranked items appear → like/hide.
- Discovery flow with a stubbed DeepSeek response and a WireMock feed server (Phase 2).

### Test doubles

- Deterministic hash-based embedding client.
- Stub DeepSeek client returning fixed scores.
- Local test profile that runs the full app without external keys.

## 13. Delivery phases

### Phase 1 — Foundation and ranked stream (MVP)

- Repository scaffolding, Docker Compose, Flyway schema.
- Google OAuth plus dev auth profile.
- Interest profile, embedding, and taste initialization.
- Manual feed add/validation, hourly ingestion, dedupe.
- Ollama embedding pipeline.
- pgvector candidate retrieval, content extraction, DeepSeek rerank/summarize.
- Ranked stream with filters.
- Feedback schema present; taste uses the profile embedding only.

### Phase 2 — AI feed discovery

- Discovery endpoint and prompt.
- Candidate validation, dedupe, and sample items.
- Discovery UI and subscribe flow.

### Phase 3 — Personalization

- Like/hide UI and feedback persistence.
- Taste-vector blending and recomputation.
- Prompt inclusion of recent likes/hides.
- Ranking-quality evaluation and threshold tuning.

### Phase 4 — Hardening

- Retention and job cleanup.
- Rate limits, quotas, and cost guards.
- Monitoring, backups, CI hardening.
- Multi-user readiness review, account deletion, and authorization isolation tests.

## 14. Alternatives considered

- **Standalone RSS MCP server.** Dropped when the product became a web application; MCP is a delivery mechanism, not the product.
- **LLM-only scoring with no embeddings.** Rejected because every new article would incur generation cost and no semantic archive would exist.
- **External embedding API.** Rejected in favor of local Ollama embeddings to avoid a second vendor and keep reading data local.
- **SQLite/H2.** Rejected because pgvector, concurrent job workers, and multi-user readiness favor Postgres.
- **MariaDB 11.7+ with native vector search.** Evaluated as a single-database alternative; rejected because its vector indexing and Java/Spring tooling are less mature than pgvector, while the product already depends on Postgres-style upserts and job claiming.
- **Dedicated vector database (Qdrant/Milvus/Weaviate).** Rejected because it adds a second database for relational data, jobs, and scores without meaningful benefit at this scale.
- **Kafka or RabbitMQ.** Rejected as unnecessary at 1–3k items/day; a Postgres job queue provides retries and backpressure with less operations.
- **Server-rendered Thymeleaf UI.** Rejected in favor of Next.js for a richer ranked-stream experience.
- **OAuth on the frontend (Auth.js).** Rejected to avoid duplicating session handling across Next.js and Spring Boot; Spring Security owns the session.
- **Event-driven microservices.** Rejected for a modular monolith at this scale.

## 15. Risks and mitigations

| Risk | Mitigation |
|---|---|
| DeepSeek proposes stale or hallucinated feed URLs | Always validate by fetching and parsing; show invalid reasons; Phase 2 only |
| Feed content truncated or missing | Extract full page text for top candidates; fall back to feed content |
| Paywalls or anti-bot pages | Extraction is best-effort; score from feed content when fetching fails |
| Ollama slow or unavailable | Batch embeddings, retries, backlog in jobs; optional native install; embeddings remain null and retry |
| DeepSeek cost or rate limits | Only top 20 candidates per user per run; hourly/daily caps; token logging; configurable limits |
| Prompt injection in feed content | Delimit content, instruct the model to ignore instructions, validate JSON, never render model output as HTML |
| Duplicate stories across feeds | Out of scope for v1; future canonical-URL or embedding-based dedupe |
| OAuth setup friction | Document Google Cloud setup; provide a dev auth profile for local work |
| Name collision or trademark | "Lodestar" is a working name; check domain and trademark before public launch |
| Copyright and retention | Store full text only for internal ranking, show links and summaries, enforce 90-day retention |

## 16. Decision log

| Date | Decision |
|---|---|
| 2026-11-06 | Product is a web application named Lodestar; MCP is out of scope |
| 2026-11-06 | Personal first, multi-user-ready schema and Google OAuth |
| 2026-11-06 | Spring Boot 3 + Next.js; Postgres 16 + pgvector; Docker Compose |
| 2026-11-06 | DeepSeek `deepseek-flash` for chat; local Ollama `nomic-embed-text-v1.5` (768 dims) for embeddings |
| 2026-11-06 | Two-stage ranking: embed all items, retrieve the top 20 candidates, extract content, rerank with DeepSeek |
| 2026-11-06 | Postgres-backed job queue with `SKIP LOCKED`; no message broker |
| 2026-11-06 | AI feed discovery is Phase 2; manual feed add ships in Phase 1 |
| 2026-11-06 | Feedback-driven taste tuning is Phase 3 |
| 2026-11-06 | Keep Postgres + pgvector after evaluating MariaDB, SQLite, and dedicated vector databases |
| 2026-11-06 | Use Spring `RestClient` for DeepSeek/Ollama instead of Spring AI; provider calls are two simple JSON endpoints |
