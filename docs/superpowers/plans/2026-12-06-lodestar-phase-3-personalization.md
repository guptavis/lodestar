# Lodestar Phase 3 — Personalization (Feedback) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let users like and hide stream items; persist that feedback, feed it into taste-vector blending and the DeepSeek ranking prompt, and reflect it in the stream (hidden items disappear, liked items are marked).

**Architecture:** A `FeedbackService` and `POST /api/items/{articleId}/feedback` endpoint write to the existing `feedback` table (created in Phase 1) and enqueue `recompute_taste` + `score_user_articles` jobs. The stream query gains a `LEFT JOIN feedback` so each item carries its current feedback action. The Next.js stream page renders Like/Hide buttons with optimistic updates. Taste blending, prompt inclusion, and hidden-item filtering already exist from Phase 1 scaffolding.

**Tech Stack:** Java 21, Spring Boot 3.5.6, `JdbcClient`, Testcontainers, Next.js App Router, TypeScript, Tailwind, Playwright.

**Spec:** `docs/superpowers/specs/2026-11-06-lodestar-design.md` (sections 6.3 Taste vector, 6.6 Rerank, 6.8 Feedback, 8 API, 9 Security).

## Global Constraints

- Java 21, Spring Boot 3.5.6, Maven; no JPA — `JdbcClient` with explicit SQL.
- Feedback `action` is constrained by the schema to `like`/`hide`; the API additionally accepts `none` (delete).
- API errors use RFC 7807 `application/problem+json` via `ApiException` / `GlobalExceptionHandler`.
- Rate limit for feedback is a fixed 60/min per user (mirrors the fixed constants in `FeedService`).
- Feedback must only apply to articles in the user's own subscribed feeds (authorization isolation).
- TDD: write the failing test, run it, implement, run it, commit after every task.

---

## File Structure

```
backend/src/main/java/com/lodestar/ranking/
  FeedbackRepository.java          (modify: add upsert/remove/isInUserStream)
  FeedbackService.java             (new)
  FeedbackController.java          (new)
  ScoredItem.java                  (modify: add feedback field)
  ScoreRepository.java             (modify: LEFT JOIN feedback)
backend/src/test/java/com/lodestar/ranking/
  FeedbackApiTest.java             (new)
  StreamApiTest.java               (modify: assert feedback field)
web/src/lib/api.ts                 (modify: ScoredItem.feedback)
web/src/components/ItemCard.tsx    (modify: like/hide buttons)
web/src/app/page.tsx               (modify: optimistic feedback handler)
web/tests/stream.spec.ts           (modify: like/hide e2e)
```

---

### Task 1: Feedback write path

**Files:**
- Modify: `backend/src/main/java/com/lodestar/ranking/FeedbackRepository.java`
- Create: `backend/src/main/java/com/lodestar/ranking/FeedbackService.java`
- Create: `backend/src/main/java/com/lodestar/ranking/FeedbackController.java`
- Test: `backend/src/test/java/com/lodestar/ranking/FeedbackApiTest.java`

**Interfaces:**
- Consumes: `JdbcClient`; `InMemoryRateLimiter.check(String, int, Duration)`; `JobRepository.enqueue(String, String)`, `JobRepository.existsActive(String, String)`; `ApiException(HttpStatus, String)`; `UserService.currentUser(Authentication)`; `ObjectMapper`.
- Produces: `FeedbackRepository.upsert(UUID, long, String)`, `.remove(UUID, long)`, `.isInUserStream(UUID, long)`; `FeedbackService.apply(UUID, long, String)`; `POST /api/items/{articleId}/feedback` returning `204`.

- [ ] **Step 1: Write the failing API test**

`backend/src/test/java/com/lodestar/ranking/FeedbackApiTest.java`:

```java
package com.lodestar.ranking;

import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FeedbackApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    User user;
    long feedId;
    long articleId;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        user = userRepository.upsert(UUID.randomUUID(), "dev",
                "feedback-" + UUID.randomUUID(), null, null);
        feedId = feeds.upsert("https://feedback.example/feed.xml", null, "Feedback Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        articleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title, link)
                        values (:feedId, 'feedback-1', 'Feedback article',
                            'https://feedback.example/1')
                        returning id
                        """)
                .param("feedId", feedId)
                .query(Long.class)
                .single();
    }

    @Test
    void likesAnArticleAndEnqueuesJobs() throws Exception {
        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNoContent());

        assertThat(feedbackAction()).isEqualTo("like");
        assertThat(jobTypes()).contains("recompute_taste", "score_user_articles");
    }

    @Test
    void hidesAnArticle() throws Exception {
        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"hide\"}"))
                .andExpect(status().isNoContent());

        assertThat(feedbackAction()).isEqualTo("hide");
    }

    @Test
    void noneRemovesExistingFeedback() throws Exception {
        jdbc.sql("insert into feedback (user_id, article_id, action) values (:u, :a, 'like')")
                .param("u", user.id()).param("a", articleId).update();

        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"none\"}"))
                .andExpect(status().isNoContent());

        assertThat(feedbackAction()).isNull();
    }

    @Test
    void rejectsAnInvalidAction() throws Exception {
        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"meh\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("action must be one of like, hide, none"));
    }

    @Test
    void rejectsFeedbackForAnArticleTheUserDoesNotSubscribeTo() throws Exception {
        User other = userRepository.upsert(UUID.randomUUID(), "dev",
                "feedback-other-" + UUID.randomUUID(), null, null);

        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(other)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void enforcesTheFeedbackRateLimit() throws Exception {
        for (int attempt = 0; attempt < 60; attempt++) {
            mvc.perform(post("/api/items/" + articleId + "/feedback")
                            .with(csrf())
                            .with(authentication(tokenFor(user)))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"action\":\"like\"}"))
                    .andExpect(status().isNoContent());
        }

        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Rate limit exceeded"));
    }

    private Authentication tokenFor(User value) {
        return new UsernamePasswordAuthenticationToken(
                value, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    private String feedbackAction() {
        return jdbc.sql("select action from feedback where user_id = :u and article_id = :a")
                .param("u", user.id()).param("a", articleId)
                .query(String.class).list().stream().findFirst().orElse(null);
    }

    private List<String> jobTypes() {
        return jdbc.sql("select type from jobs order by type").query(String.class).list();
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run:

```bash
cd backend
DOCKER_HOST="unix://$HOME/.colima/default/docker.sock" TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE="/var/run/docker.sock" mvn -q -Dtest=FeedbackApiTest test
```

Expected: FAIL (404 — `POST /api/items/{articleId}/feedback` does not exist).

- [ ] **Step 3: Add the repository methods**

In `backend/src/main/java/com/lodestar/ranking/FeedbackRepository.java`, add after `recentTitles`:

```java
    public void upsert(UUID userId, long articleId, String action) {
        jdbc.sql("""
                        insert into feedback (user_id, article_id, action)
                        values (:userId, :articleId, :action)
                        on conflict (user_id, article_id) do update set
                            action = excluded.action, updated_at = now()
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .param("action", action)
                .update();
    }

    public void remove(UUID userId, long articleId) {
        jdbc.sql("""
                        delete from feedback
                        where user_id = :userId and article_id = :articleId
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .update();
    }

    public boolean isInUserStream(UUID userId, long articleId) {
        Integer count = jdbc.sql("""
                        select count(*) from articles a
                        join subscriptions s on s.feed_id = a.feed_id and s.user_id = :userId
                        where a.id = :articleId
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .query(Integer.class)
                .single();
        return count != null && count > 0;
    }
```

- [ ] **Step 4: Implement the service**

`backend/src/main/java/com/lodestar/ranking/FeedbackService.java`:

```java
package com.lodestar.ranking;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.common.ApiException;
import com.lodestar.common.InMemoryRateLimiter;
import com.lodestar.jobs.JobRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class FeedbackService {

    private static final int FEEDBACK_PER_MINUTE = 60;
    private static final Set<String> ACTIONS = Set.of("like", "hide", "none");

    private final FeedbackRepository feedback;
    private final InMemoryRateLimiter rateLimiter;
    private final JobRepository jobs;
    private final ObjectMapper objectMapper;

    public FeedbackService(
            FeedbackRepository feedback,
            InMemoryRateLimiter rateLimiter,
            JobRepository jobs,
            ObjectMapper objectMapper) {
        this.feedback = feedback;
        this.rateLimiter = rateLimiter;
        this.jobs = jobs;
        this.objectMapper = objectMapper;
    }

    public void apply(UUID userId, long articleId, String action) {
        if (action == null || !ACTIONS.contains(action)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "action must be one of like, hide, none");
        }
        rateLimiter.check("feedback:" + userId, FEEDBACK_PER_MINUTE, Duration.ofMinutes(1));
        if (!feedback.isInUserStream(userId, articleId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Article not found");
        }
        if ("none".equals(action)) {
            feedback.remove(userId, articleId);
        } else {
            feedback.upsert(userId, articleId, action);
        }
        enqueueIfAbsent("recompute_taste", userId);
        enqueueIfAbsent("score_user_articles", userId);
    }

    private void enqueueIfAbsent(String type, UUID userId) {
        String payload = payload(userId);
        if (!jobs.existsActive(type, payload)) {
            jobs.enqueue(type, payload);
        }
    }

    private String payload(UUID userId) {
        try {
            return objectMapper.writeValueAsString(Map.of("userId", userId.toString()));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize job payload", ex);
        }
    }
}
```

- [ ] **Step 5: Implement the controller**

`backend/src/main/java/com/lodestar/ranking/FeedbackController.java`:

```java
package com.lodestar.ranking;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class FeedbackController {

    private final UserService users;
    private final FeedbackService feedback;

    public FeedbackController(UserService users, FeedbackService feedback) {
        this.users = users;
        this.feedback = feedback;
    }

    @PostMapping("/api/items/{articleId}/feedback")
    public ResponseEntity<Void> feedback(
            @PathVariable long articleId,
            @Valid @RequestBody FeedbackRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        feedback.apply(user.id(), articleId, request.action());
        return ResponseEntity.noContent().build();
    }

    public record FeedbackRequest(
            @NotBlank(message = "action is required")
            String action) {
    }
}
```

- [ ] **Step 6: Run the test to verify it passes**

Run the same command as Step 2. Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add backend/src/main/java/com/lodestar/ranking backend/src/test/java/com/lodestar/ranking
git commit -m "feat: add like/hide feedback endpoint and job wiring"
```

---

### Task 2: Persist feedback in the stream response

**Files:**
- Modify: `backend/src/main/java/com/lodestar/ranking/ScoredItem.java`
- Modify: `backend/src/main/java/com/lodestar/ranking/ScoreRepository.java`
- Test: `backend/src/test/java/com/lodestar/ranking/StreamApiTest.java`

**Interfaces:**
- Consumes: `ScoredItem` (add nullable `String feedback`); `ScoreRepository.findItems(...)`.
- Produces: `ScoredItem` with a final `String feedback` accessor; `/api/items` items carry `feedback` (`"like"`/`"hide"`/`null`).

- [ ] **Step 1: Write the failing stream test addition**

In `backend/src/test/java/com/lodestar/ranking/StreamApiTest.java`, add a test method:

```java
    @Test
    void returnsTheUsersFeedbackOnEachItem() throws Exception {
        jdbc.sql("insert into feedback (user_id, article_id, action) values (:u, :a, 'like')")
                .param("u", user.id()).param("a", top).update();

        mvc.perform(get("/api/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].title").value("Top"))
                .andExpect(jsonPath("$.items[0].feedback").value("like"))
                .andExpect(jsonPath("$.items[1].feedback").value(
                        org.hamcrest.Matchers.nullValue()));
    }
```

- [ ] **Step 2: Run it to verify it fails**

Run:

```bash
cd backend
DOCKER_HOST="unix://$HOME/.colima/default/docker.sock" TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE="/var/run/docker.sock" mvn -q -Dtest=StreamApiTest test
```

Expected: FAIL (`$.items[0].feedback` does not exist).

- [ ] **Step 3: Add the field to ScoredItem**

`backend/src/main/java/com/lodestar/ranking/ScoredItem.java` becomes:

```java
package com.lodestar.ranking;

import java.time.Instant;

public record ScoredItem(
        long articleId,
        long feedId,
        String title,
        String link,
        String source,
        Instant publishedAt,
        int relevance,
        String summary,
        String reason,
        String feedback
) {
}
```

- [ ] **Step 4: Update the stream query**

In `backend/src/main/java/com/lodestar/ranking/ScoreRepository.java`, replace the `findItems` SQL and mapper. The new body:

```java
    public List<ScoredItem> findItems(
            UUID userId,
            int profileVersion,
            int minScore,
            Long feedId,
            Instant since,
            int offset,
            int limit) {
        StringBuilder sql = new StringBuilder("""
                select a.id as article_id, a.feed_id, a.title, a.link,
                    f.title as feed_title,
                    coalesce(a.published_at, a.fetched_at) as published_at,
                    sc.relevance, sc.summary, sc.reason,
                    fb.action as feedback
                from article_scores sc
                join articles a on a.id = sc.article_id
                join feeds f on f.id = a.feed_id
                left join feedback fb on fb.user_id = :userId and fb.article_id = a.id
                where sc.user_id = :userId
                  and sc.profile_version = :version
                  and sc.relevance >= :minScore
                  and (fb.action is null or fb.action <> 'hide')
                """);
        if (feedId != null) {
            sql.append(" and a.feed_id = :feedId\n");
        }
        if (since != null) {
            sql.append(" and coalesce(a.published_at, a.fetched_at) >= :since\n");
        }
        sql.append("""
                order by sc.relevance desc,
                    coalesce(a.published_at, a.fetched_at) desc, a.id desc
                limit :limit offset :offset
                """);
        JdbcClient.StatementSpec statement = jdbc.sql(sql.toString())
                .param("userId", userId)
                .param("version", profileVersion)
                .param("minScore", minScore)
                .param("limit", limit)
                .param("offset", offset);
        if (feedId != null) {
            statement = statement.param("feedId", feedId);
        }
        if (since != null) {
            statement = statement.param("since", Timestamp.from(since));
        }
        return statement.query((rs, rowNum) -> new ScoredItem(
                        rs.getLong("article_id"),
                        rs.getLong("feed_id"),
                        rs.getString("title"),
                        rs.getString("link"),
                        rs.getString("feed_title"),
                        rs.getTimestamp("published_at").toInstant(),
                        rs.getInt("relevance"),
                        rs.getString("summary"),
                        rs.getString("reason"),
                        rs.getString("feedback")))
                .list();
    }
```

- [ ] **Step 5: Run the test to verify it passes**

Run the Step 2 command. Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main/java/com/lodestar/ranking backend/src/test/java/com/lodestar/ranking
git commit -m "feat: include the user's feedback action in stream items"
```

---

### Task 3: Like/hide UI

**Files:**
- Modify: `web/src/lib/api.ts`
- Modify: `web/src/components/ItemCard.tsx`
- Modify: `web/src/app/page.tsx`

**Interfaces:**
- Consumes: `ScoredItem` type; `api<T>(path, init)`.
- Produces: `ScoredItem.feedback`; `ItemCard` with `onFeedback`; stream page feedback handler.

- [ ] **Step 1: Add the feedback field to the type**

In `web/src/lib/api.ts`, add `feedback` to `ScoredItem`:

```ts
export type ScoredItem = {
  articleId: number;
  feedId: number;
  title: string;
  link: string | null;
  source: string | null;
  publishedAt: string;
  relevance: number;
  summary: string | null;
  reason: string | null;
  feedback: "like" | "hide" | null;
};
```

- [ ] **Step 2: Add like/hide buttons to ItemCard**

Replace `web/src/components/ItemCard.tsx` with:

```tsx
import type { ScoredItem } from "@/lib/api";

export function ItemCard({
  item,
  onFeedback,
}: {
  item: ScoredItem;
  onFeedback: (action: "like" | "none" | "hide") => void;
}) {
  const date = new Date(item.publishedAt).toLocaleDateString(undefined, {
    month: "short",
    day: "numeric",
    year: "numeric",
  });
  const liked = item.feedback === "like";

  return (
    <article className="rounded-lg border border-slate-200 bg-white p-5 shadow-sm">
      <div className="flex items-start justify-between gap-4">
        <div>
          <p className="text-xs uppercase tracking-wide text-slate-500">{item.source}</p>
          <h2 className="mt-1 text-lg font-semibold text-slate-900">
            {item.link ? (
              <a href={item.link} target="_blank" rel="noreferrer" className="hover:underline">
                {item.title}
              </a>
            ) : item.title}
          </h2>
          <p className="mt-1 text-xs text-slate-500">{date}</p>
        </div>
        <span className="rounded-full bg-emerald-50 px-2 py-1 text-xs font-semibold text-emerald-700">
          {item.relevance}
        </span>
      </div>
      {item.summary ? <p className="mt-3 text-sm leading-6 text-slate-700">{item.summary}</p> : null}
      {item.reason ? <p className="mt-2 text-sm italic text-slate-500">{item.reason}</p> : null}
      <div className="mt-3 flex gap-4 text-sm">
        <button
          type="button"
          onClick={() => onFeedback(liked ? "none" : "like")}
          className={liked ? "font-semibold text-emerald-700" : "text-slate-500 hover:text-slate-900"}
        >
          {liked ? "Liked" : "Like"}
        </button>
        <button
          type="button"
          onClick={() => onFeedback("hide")}
          className="text-slate-500 hover:text-red-600"
        >
          Hide
        </button>
      </div>
    </article>
  );
}
```

- [ ] **Step 3: Wire the optimistic handler into the stream page**

In `web/src/app/page.tsx`, add a `feedback` handler inside `Stream` and pass it to `ItemCard`. Add after the `updateFilter` function:

```tsx
  async function feedback(articleId: number, action: "like" | "none" | "hide") {
    if (action === "hide") {
      setItems((current) => current.filter((item) => item.articleId !== articleId));
    } else {
      setItems((current) => current.map((item) =>
        item.articleId === articleId
          ? { ...item, feedback: action === "like" ? "like" : null }
          : item,
      ));
    }
    try {
      await api(`/api/items/${articleId}/feedback`, {
        method: "POST",
        body: JSON.stringify({ action }),
      });
    } catch {
      void loadPage(0);
    }
  }
```

And change the item render from `<ItemCard key={item.articleId} item={item} />` to:

```tsx
<ItemCard key={item.articleId} item={item} onFeedback={feedback} />
```

- [ ] **Step 4: Run lint and typecheck**

Run:

```bash
cd web
npm run lint
npm run typecheck
```

Expected: no errors.

- [ ] **Step 5: Commit**

```bash
git add web/src/lib/api.ts web/src/components/ItemCard.tsx web/src/app/page.tsx
git commit -m "feat: add like and hide buttons to the stream"
```

---

### Task 4: End-to-end feedback test

**Files:**
- Modify: `web/tests/stream.spec.ts`

**Interfaces:**
- Consumes: Playwright `@playwright/test`; the stream page behavior from Task 3.

- [ ] **Step 1: Write the e2e test**

Add a test to `web/tests/stream.spec.ts` that mocks `/api/items`, `/api/me`, and `/api/feeds`, then asserts liking marks an item "Liked" and hiding removes it and posts to the backend. See the existing `stream.spec.ts` for the `page.route` conventions.

- [ ] **Step 2: Run the e2e test**

Run:

```bash
cd web
npx playwright test tests/stream.spec.ts
```

Expected: PASS.

- [ ] **Step 3: Commit**

```bash
git add web/tests/stream.spec.ts
git commit -m "test: cover like and hide end to end"
```

---

### Final verification

```bash
cd backend
DOCKER_HOST="unix://$HOME/.colima/default/docker.sock" TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE="/var/run/docker.sock" mvn verify

cd ../web
npm run lint && npm run typecheck && npm run build
npx playwright test
```

Expected: all green.

---

## Self-Review Notes

- **Spec coverage:** §6.8 (like/hide upserts feedback, `none` deletes, hidden items disappear immediately, feedback enqueues `recompute_taste` + `score_user_articles`) is Task 1 + Task 3. §8 (`POST /api/items/{articleId}/feedback`) is Task 1. §9 (feedback rate limit 60/min) is Task 1. §3/§6.3 (liked state reflected, taste blending) is Task 2 + Task 3. Taste blending, prompt inclusion, and hidden filtering were already implemented in Phase 1.
- **Placeholder scan:** none.
- **Type consistency:** `ScoredItem.feedback` (`"like"`/`"hide"`/`null`) matches `ScoreRepository`'s `fb.action`, `FeedbackRepository.upsert/remove`'s `action`, `FeedbackService`'s `ACTIONS`, and the TypeScript `ScoredItem.feedback` union.
