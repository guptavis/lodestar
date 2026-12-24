# Learning Platform Implementation Plan

## Milestone 1: Core loop

- Add Flyway V9 and FSRS dependency/configuration.
- Add question, review card, review log, reading activity repositories and FSRS service with tests.
- Add quiz generation/cache, review answer/queue, overview, and article detail APIs with MockMvc + Testcontainers tests.
- Replace the header shell with the learning shell; move stream to `/stream`, add Today `/`, Review `/review`, article study `/articles/[id]`.
- Extract shared Markdown/ArticleReader components; add Recall tab to drawer and study page.
- Add Review and Today pages, update existing e2e tests, add core-loop Playwright tests.

## Milestone 2: Weekly synthesis

- Add Flyway V10, activity aggregation, JSON prompt/parser, cache/staleness, endpoints and tests.
- Add `/learn` This Week view with empty, ready, and stale states; add Today preview.

## Milestone 3: Tracks

- Add Flyway V11, track repositories/services/controllers, ownership and snapshot tests.
- Add track suggestions from ranked stream and auto-completion on article quiz completion.
- Add Learn Tracks UI, `/tracks/[id]`, add-to-track controls in article study, and Today next-up.

## Verification

- Backend: `DOCKER_HOST=unix://$HOME/.colima/default/docker.sock TESTCONTAINERS_RYUK_DISABLED=true ./gradlew test` from `backend/`.
- Frontend: `npm run typecheck`, `npm run lint`, `npm run test:e2e`, and `npm run build` from `web/`.
- Deploy only after checks pass and user confirms.
