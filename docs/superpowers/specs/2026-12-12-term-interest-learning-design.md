# Term-Interest Learning (long-term ranking signal)

## 1. Summary

Add an internal, cumulative, weighted term-interest model per user, built from
liked and disliked articles, and feed it into the ranking prompt so the LLM
ranker has a rich, explainable memory of the reader's interests — instead of the
current shallow "last 5 liked / last 5 disliked titles".

## 2. Problem and goals

### Problem

The ranker's only *explicit* memory of a reader is the interest-profile text plus
five recent liked titles and five recent disliked titles. This discards almost all
of a user's feedback history and loses the long-term signal that "this reader keeps
liking articles about X and disliking Y".

### Goals

- Extract topical terms from every liked/disliked article.
- Accumulate a weighted term list per user (liked terms positive, disliked terms
  negative), aggregated across **all** history rather than a fixed window.
- Feed the top positive and top negative terms into the ranking prompt.

### Non-goals (v1)

- No user-facing UI; tags are fully automatic and internal only.
- No re-ranking of already-scored items ("frozen scores" stay frozen; this change
  is future-only).
- No time-decay of weights (deferred).
- No term extraction from `hide` actions — hide is neutral by design.

## 3. Design

### 3.1 Data model

New migration `V6__user_interests.sql`:

```sql
CREATE TABLE user_interests (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    term TEXT NOT NULL,
    weight REAL NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, term)
);
CREATE INDEX user_interests_user_idx ON user_interests (user_id);
```

### 3.2 Extraction

- New job type `extract_interest_terms`, payload `{"userId":"…","articleId":N,"action":"like|dislike"}`.
- `FeedbackService.apply` enqueues it **only** when `action` is `like` or `dislike`
  (alongside the existing `recompute_taste` and `score_user_articles` jobs).
- A new job handler asks DeepSeek (JSON output, same pattern as `SummarizeService`)
  for 5–12 topical terms, given the article title + AI summary, falling back to
  truncated content when no summary exists. Expected response shape:
  `{"terms":["term1","term2",…]}`.

### 3.3 Weighting

- On `like`: each extracted term's weight `+1`.
- On `dislike`: each extracted term's weight `-1`.
- Implemented via `insert … on conflict (user_id, term) do update set
  weight = user_interests.weight ± 1, updated_at = now()`.
- Cap per user to the top ~100 terms by absolute weight to bound growth
  (prune lowest-|weight| terms on insert when over the cap).

### 3.4 Ranking prompt

`RankingService.buildRankPrompt` replaces the "recent liked/disliked titles"
sections with accumulated terms:

```
Interest profile: <text>
Topics the reader likes: rust, postgres, distributed-systems, …
Topics the reader dislikes: crypto, nft, …
```

Top ~20 positive and top ~20 negative terms by weight. The interest-profile text
is kept.

### 3.5 Trigger flow

`like` / `dislike` → enqueues `recompute_taste`, `score_user_articles`, and
`extract_interest_terms`. Extraction is async, so the very next ranking after a
feedback may run before its terms land; they are present from the ranking after
that (acceptable for future-only).

## 4. Components / files touched

- `backend/src/main/resources/db/migration/V6__user_interests.sql` (new)
- `backend/src/main/java/com/lodestar/ranking/InterestRepository.java` (new)
  - `applyDelta(userId, term, delta)` (upsert `±1` + prune to cap)
  - `topLiked(userId, limit)` — terms with `weight > 0`, ordered by `weight desc`
  - `topDisliked(userId, limit)` — terms with `weight < 0`, ordered by `weight asc`
- `backend/src/main/java/com/lodestar/ranking/InterestExtractionService.java` (new)
  - prompt + parse `{"terms":[…]}` via `ChatClient` (JSON)
- `backend/src/main/java/com/lodestar/ranking/ExtractInterestTermsJobHandler.java` (new)
  - implements `JobHandler` with `type()` returning `"extract_interest_terms"`
    (auto-registered via `JobHandlerRegistry`, no explicit wiring)
- `backend/src/main/java/com/lodestar/ranking/FeedbackService.java` (enqueue new job)
- `backend/src/main/java/com/lodestar/ranking/RankingService.java` (prompt change)

## 5. Error handling

- If extraction fails or returns no terms, log and drop the job; it must never
  block feedback or ranking.
- Invalid JSON / missing `terms` is treated as an empty extraction (no-op), mirroring
  existing `RankingParseException` handling.

## 6. Testing

- **Integration** (`InterestApiTest`-style): like/dislike enqueues
  `extract_interest_terms`; a fake chat client returns terms; weights update to the
  expected ±1 values; a second like on the same term accumulates.
- **Prompt**: with terms present, `buildRankPrompt` output contains the "Topics the
  reader likes/dislikes" sections and no longer lists the five titles.
- **Cap**: exceeding the per-user term cap prunes lowest-|weight| terms.

## 7. Follow-ups (deferred)

- Time-decay (`weight = weight * decay`) on a schedule.
- Surface terms to a "Your interests" panel.
- Re-rank existing stream items on feedback (unfreeze scores).
