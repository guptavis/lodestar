# Learning Platform Design

## Goal

Turn Lodestar from a feed reader into a closed learning loop: discover and read articles in your ranked stream, check recall with multiple-choice questions, review via FSRS, synthesize the week, and work through lightweight learning tracks.

## Principles

- Keep the Lodestar navy/gold brand and editorial tone.
- Learning-first shell; no streaks, points, or leaderboards in v1.
- Calm, focused review and study surfaces; compact stream.
- Multiple-choice recall only in v1.
- All learning output is untrusted model output and is validated.
- User data is strictly scoped by user id; answers are never exposed before submission.
- Snapshot article metadata in learning records so review/tracks survive the 90-day article retention cleanup.
- Keep existing summary/chat/feedback behavior intact and extract shared reader components instead of rewriting it.

## Navigation and UI

- Desktop 220px navy sidebar: Today `/`, Read `/stream`, Review `/review` with due badge, Learn `/learn`, then Feeds, Settings, and account/logout.
- Mobile: compact top brand bar with secondary links, bottom navigation with Today, Read, Review, Learn.
- Routes: `/`, `/stream`, `/review`, `/learn`, `/tracks/[id]`, `/articles/[id]`, plus existing `/feeds`, `/settings`, `/popular`, `/onboarding`, `/login`.
- Shared article reader with Summary / Recall / Discuss tabs, used in the existing summary drawer and on the full study page.
- Visual language: deep navy navigation, warm off-white canvas, restrained gold accents, crisp borders, generous spacing, Inter typography, light mode only.

## Learning Loop

1. Reader opens an article summary; reading activity is recorded.
2. Recall tab generates or returns three cached multiple-choice questions from the detailed summary.
3. Submitting an answer shows correctness, explanation, and source excerpt, updates the user's FSRS card (Good for correct, Again for incorrect), and logs the review.
4. Due questions appear in `/review`, one at a time, until the session cap or queue is empty.
5. `/learn` shows a cached weekly synthesis and lightweight tracks.
6. Tracks group articles toward a goal, suggest candidates from the ranked stream, and complete items automatically after their quiz or manually.

## Backend Design

- Flyway `V9__learning.sql`: `article_questions`, `review_cards`, `review_logs`, `article_reading`.
- Flyway `V10__weekly_synthesis.sql`: `weekly_syntheses`.
- Flyway `V11__learning_tracks.sql`: `learning_tracks`, `learning_track_items`.
- FSRS scheduler uses `io.github.open-spaced-repetition:fsrs`; correct answers map to Good, incorrect to Again. Daily queue uses no intraday learning steps.
- Quiz generation returns exactly three multiple-choice questions, four options each, validated JSON, cached once per article.
- Weekly synthesis is structured JSON based on the user's week of reading and review activity; empty weeks make no AI call; source count detects staleness.
- Track suggestions choose only from allowed ranked article ids returned by the stream query.

## API

- `GET /api/items/{articleId}` — article metadata for the study page.
- `GET /api/items/{articleId}/quiz` — cached quiz or 404.
- `POST /api/items/{articleId}/quiz` — cached or newly generated quiz.
- `GET /api/review?limit=10` — due queue without answers.
- `POST /api/learning/questions/{questionId}/answer` — grade, schedule, log, and return feedback.
- `GET /api/learning/overview` — due count and next due date.
- `GET /api/learning/weekly` and `POST /api/learning/weekly` — weekly synthesis state and generation.
- `/api/tracks` CRUD, track item management, and `POST /api/tracks/{id}/suggestions`.

## Tests

- Backend integration tests against PostgreSQL cover migration, access control, quiz cache, answer secrecy, FSRS progression, weekly synthesis state, and track ownership/retention snapshots.
- Playwright covers the new shell (desktop/mobile), Today, article study recall flow, Review session, weekly view, and tracks.
- Existing summary/chat/stream suites remain green.
