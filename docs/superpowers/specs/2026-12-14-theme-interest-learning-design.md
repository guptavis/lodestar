# Theme-Based Interest Learning

## 1. Summary

Replace the per-article keyword extraction (`user_interests`) with a batch,
threshold-gated **theme synthesis**. After enough feedback accumulates, an LLM
synthesizes a small set of high-level *themes* (topics) the reader likes and
dislikes, and those themes — not brittle per-article keywords — are fed into the
ranking prompt.

## 2. Problem and goals

### Problem

The current keyword approach learns from every like/dislike immediately. A single
dislike ("Grafana's AI model catches failing agents") produced ~10 negative terms
including "ai agents", which then caused the ranker to bury a directly relevant
article ("Meet Skydive" — applied LLM engineering) as "disliked agent topic". The
signal is too thin, too immediate, and too literal (keywords vs. meaning).

### Goals

- Learn only from a **repetitive** signal (many likes/dislikes), never one.
- Learn **themes/topics**, not surface keywords.
- Likes and dislikes both contribute, long-term and adaptively.

## 3. Design

### 3.1 Trigger (repetitive and improving)

- `N` = total likes + dislikes for the user.
- First synthesis when `N >= 20`.
- Re-synthesize every `+10` (at 20, 30, 40, …), re-reading the full history to
  refine the themes.
- Implemented in `FeedbackService`: on like/dislike, if
  `N >= 20 && (N - lastSynthesizedCount) >= 10`, enqueue `synthesize_interest_themes`.

### 3.2 Synthesis

- New job `synthesize_interest_themes` (payload `{"userId":…}`).
- Collect the reader's recent liked articles and disliked articles
  (title + AI summary, fallback summary), up to 50 each.
- LLM prompt asks for **3–5 liked themes** and **3–5 disliked themes**
  (concise, lowercase topic phrases; no product/company names).
- Parse `{"liked_themes":[…] ,"disliked_themes":[…]}`.

### 3.3 Storage

New migration `V7__user_interest_themes.sql`:

```sql
CREATE TABLE user_interest_themes (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    liked_themes TEXT NOT NULL DEFAULT '',
    disliked_themes TEXT NOT NULL DEFAULT '',
    feedback_count INT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
```

Themes stored newline-joined in `TEXT` columns; `feedback_count` records the
count at the last synthesis (for the `+10` trigger).

### 3.4 Ranking prompt

`RankingService` loads the stored themes and feeds:

```
Themes the reader likes: …
Themes the reader dislikes: …
```

replacing the keyword "Topics the reader likes/dislikes" sections.

### 3.5 Cleanup

- Stop enqueueing `extract_interest_terms` (no more per-article keyword extraction).
- Keep the `user_interests` table and its data (unused, easy to revert). The
  keyword extraction service/repository/handler remain but are no longer invoked.

## 4. Components / files

- `backend/src/main/resources/db/migration/V7__user_interest_themes.sql` (new)
- `backend/src/main/java/com/lodestar/ranking/InterestThemeRepository.java` (new)
  - `findThemes(userId) -> Optional<Themes(liked, disliked, feedbackCount)>`
  - `upsertThemes(userId, liked, disliked, feedbackCount)`
  - `countFeedback(userId) -> int` (count of like + dislike)
- `backend/src/main/java/com/lodestar/ranking/InterestThemeService.java` (new)
  - `synthesize(userId)` — loads articles, calls LLM, upserts themes
- `backend/src/main/java/com/lodestar/ranking/SynthesizeInterestThemesJobHandler.java` (new)
  - `JobHandler` with `type()` = `"synthesize_interest_themes"`
- `backend/src/main/java/com/lodestar/ranking/FeedbackService.java` (modify)
  - replace keyword-extraction enqueue with threshold-gated synthesis enqueue
- `backend/src/main/java/com/lodestar/ranking/FeedbackRepository.java` (modify)
  - add `recentArticleText(userId, action, limit)` returning title+summary
- `backend/src/main/java/com/lodestar/ranking/RankingService.java` (modify)
  - swap `InterestRepository` (keywords) for `InterestThemeRepository` (themes)
  - prompt labels "Topics" → "Themes"

## 5. Error handling

- Synthesis failure (invalid JSON / empty) is non-fatal: log and leave themes
  unchanged (ranking falls back to profile only).

## 6. Testing

- `InterestThemeRepositoryTest`: upsert/find round-trip, `countFeedback`.
- `InterestThemeServiceTest` (fake chat): synthesizes liked+disliked themes and
  persists them; ignores invalid LLM output.
- `SynthesizeInterestThemesJobHandlerTest`: type + payload parse + delegation.
- `FeedbackApiTest`: single like/dislike does NOT enqueue synthesis (below 20);
  20th signal DOES enqueue `synthesize_interest_themes`; no `extract_interest_terms`.
- `RankingServiceTest`: rank prompt contains "Themes the reader likes/dislikes"
  when themes exist.

## 7. Follow-ups (deferred)

- Surface themes in a "Your interests" panel.
- Tune thresholds (20 / +10) based on real usage.
