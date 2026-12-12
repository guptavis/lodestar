# Lodestar Phase 4 — Hardening (Account Deletion & Isolation) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a user permanently delete their account (cascading subscriptions, scores, and feedback while leaving shared articles/feeds) and document authorization isolation with tests.

**Architecture:** A `DELETE /api/me` endpoint deletes the current user via a new `UserRepository.delete`; the existing `ON DELETE CASCADE` foreign keys remove the user's subscriptions, scores, and feedback. The frontend settings page gains a two-step confirmation "danger zone". A stream-isolation test documents that `/api/items` never leaks another user's scores. Retention, rate limits, CI, and backups were already delivered in Phase 1.

**Tech Stack:** Java 21, Spring Boot 3.5.6, `JdbcClient`, Testcontainers, Next.js App Router, TypeScript, Tailwind, Playwright.

**Spec:** `docs/superpowers/specs/2026-11-06-lodestar-design.md` (sections 9 Security "Secrets and data", 12 Testing, 13 Phase 4).

## Global Constraints

- Java 21, Spring Boot 3.5.6, Maven; no JPA — `JdbcClient` with explicit SQL.
- Account deletion cascades via existing `ON DELETE CASCADE` FKs (subscriptions, article_scores, feedback); `articles` and `feeds` are shared and must remain.
- The `dev` profile must never be enabled in production.
- API errors use RFC 7807 `application/problem+json`.
- TDD: write the failing test, run it, implement, run it, commit after every task.

---

### Task 1: Account deletion

**Files:**
- Modify: `backend/src/main/java/com/lodestar/auth/UserRepository.java`
- Modify: `backend/src/main/java/com/lodestar/auth/UserService.java`
- Modify: `backend/src/main/java/com/lodestar/auth/MeController.java`
- Test: `backend/src/test/java/com/lodestar/auth/AccountApiTest.java`

**Interfaces:**
- Consumes: `JdbcClient`; `UserService.currentUser(Authentication)`; `ApiException(HttpStatus, String)`; `jakarta.servlet.http.HttpSession`.
- Produces: `UserRepository.delete(UUID) -> int`; `UserService.delete(UUID)`; `DELETE /api/me` returning `204`.

- [ ] **Step 1: Write the failing test**

`backend/src/test/java/com/lodestar/auth/AccountApiTest.java`:

```java
package com.lodestar.auth;

import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserRepository users;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    User user;
    long feedId;
    long articleId;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        user = users.upsert(UUID.randomUUID(), "dev", "delete-" + UUID.randomUUID(), null, null);
        feedId = feeds.upsert("https://delete.example/feed.xml", null, "Delete Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        articleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title, link)
                        values (:feedId, 'delete-1', 'Shared article',
                            'https://delete.example/1')
                        returning id
                        """)
                .param("feedId", feedId)
                .query(Long.class)
                .single();
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance, summary,
                            reason, model, profile_version)
                        values (:u, :a, 80, 'Summary. Two.', 'Reason', 'deepseek-flash', 1)
                        """)
                .param("u", user.id()).param("a", articleId).update();
        jdbc.sql("insert into feedback (user_id, article_id, action) values (:u, :a, 'like')")
                .param("u", user.id()).param("a", articleId).update();
    }

    @Test
    void deletesTheAccountAndCascadesWhileKeepingSharedContent() throws Exception {
        mvc.perform(delete("/api/me").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNoContent());

        assertThat(users.findById(user.id())).isEmpty();
        assertThat(jdbc.sql("select count(*) from subscriptions where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from article_scores where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from feedback where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from articles where id = :a")
                .param("a", articleId).query(Integer.class).single()).isEqualTo(1);
        assertThat(feeds.findById(feedId)).isPresent();
    }

    @Test
    void deletedAccountCannotAuthenticate() throws Exception {
        mvc.perform(delete("/api/me").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/me").with(authentication(tokenFor(user))))
                .andExpect(status().isUnauthorized());
    }

    private Authentication tokenFor(User value) {
        return new UsernamePasswordAuthenticationToken(
                value, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
```

- [ ] **Step 2: Run it to verify it fails**

Run:

```bash
cd backend
DOCKER_HOST="unix://$HOME/.colima/default/docker.sock" TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE="/var/run/docker.sock" mvn -q -Dtest=AccountApiTest test
```

Expected: FAIL (404 — `DELETE /api/me` does not exist).

- [ ] **Step 3: Add the repository and service methods**

In `UserRepository.java`, add:

```java
    public int delete(UUID id) {
        return jdbc.sql("delete from users where id = :id")
                .param("id", id)
                .update();
    }
```

In `UserService.java`, add:

```java
    public void delete(UUID userId) {
        users.delete(userId);
    }
```

- [ ] **Step 4: Add the DELETE endpoint**

In `MeController.java`, add imports (`jakarta.servlet.http.HttpSession`, `org.springframework.http.ResponseEntity`, `org.springframework.web.bind.annotation.DeleteMapping`) and:

```java
    @DeleteMapping("/api/me")
    public ResponseEntity<Void> delete(Authentication authentication, HttpSession session) {
        User user = users.currentUser(authentication);
        users.delete(user.id());
        session.invalidate();
        return ResponseEntity.noContent().build();
    }
```

- [ ] **Step 5: Run it to verify it passes**

Run the Step 2 command. Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main/java/com/lodestar/auth backend/src/test/java/com/lodestar/auth
git commit -m "feat: add account deletion endpoint"
```

---

### Task 2: Stream authorization isolation test

**Files:**
- Modify: `backend/src/test/java/com/lodestar/ranking/StreamApiTest.java`

- [ ] **Step 1: Add the isolation test**

Add to `StreamApiTest`:

```java
    @Test
    void doesNotLeakAnotherUsersScores() throws Exception {
        long leaky = article(firstFeed, "Leaky", 1);
        UUID otherId = UUID.randomUUID();
        jdbc.sql("insert into users (id, provider, provider_subject) values (:id, 'test', :subject)")
                .param("id", otherId).param("subject", otherId.toString()).update();
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance, summary,
                            reason, model, profile_version)
                        values (:userId, :articleId, 100, 'Other. Two.', 'Other', 'deepseek-flash', 1)
                        """)
                .param("userId", otherId).param("articleId", leaky).update();

        mvc.perform(get("/api/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.title == 'Leaky')]").isEmpty());
    }
```

- [ ] **Step 2: Run it to verify it passes**

Run:

```bash
cd backend
DOCKER_HOST="unix://$HOME/.colima/default/docker.sock" TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE="/var/run/docker.sock" mvn -q -Dtest=StreamApiTest test
```

Expected: PASS.

- [ ] **Step 3: Commit**

```bash
git add backend/src/test/java/com/lodestar/ranking/StreamApiTest.java
git commit -m "test: verify the stream does not leak other users' scores"
```

---

### Task 3: Delete account UI

**Files:**
- Modify: `web/src/app/settings/page.tsx`

- [ ] **Step 1: Add the danger zone**

Add `useRouter` import and a two-step confirmation section. The relevant additions to `settings/page.tsx`:

```tsx
import { useRouter } from "next/navigation";
```

```tsx
  const router = useRouter();
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [deleting, setDeleting] = useState(false);

  async function deleteAccount() {
    setDeleting(true);
    setError(null);
    try {
      await api("/api/me", { method: "DELETE" });
      router.replace("/login");
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "Could not delete your account");
      setDeleting(false);
    }
  }
```

And a danger-zone section after the form:

```tsx
      <section className="border-t border-slate-200 pt-6">
        <h2 className="text-lg font-semibold text-red-700">Danger zone</h2>
        {confirmingDelete ? (
          <div className="mt-2 space-y-2">
            <p className="text-sm text-slate-600">
              This permanently deletes your account, subscriptions, scores, and feedback.
              Shared articles and feeds remain.
            </p>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={deleteAccount}
                disabled={deleting}
                className="rounded-md bg-red-600 px-4 py-2 text-sm font-medium text-white disabled:opacity-50"
              >
                {deleting ? "Deleting…" : "Confirm delete"}
              </button>
              <button
                type="button"
                onClick={() => setConfirmingDelete(false)}
                className="rounded-md border border-slate-300 px-4 py-2 text-sm text-slate-600"
              >
                Cancel
              </button>
            </div>
          </div>
        ) : (
          <button
            type="button"
            onClick={() => setConfirmingDelete(true)}
            className="mt-2 rounded-md border border-red-300 px-4 py-2 text-sm font-medium text-red-700 hover:bg-red-50"
          >
            Delete account
          </button>
        )}
      </section>
```

- [ ] **Step 2: Run lint and typecheck**

```bash
cd web
npm run lint
npm run typecheck
```

Expected: no errors.

- [ ] **Step 3: Commit**

```bash
git add web/src/app/settings/page.tsx
git commit -m "feat: add account deletion to settings"
```

---

### Task 4: End-to-end delete test

**Files:**
- Modify: `web/tests/stream.spec.ts`

- [ ] **Step 1: Add the e2e test**

```ts
test("deletes the account", async ({ page }) => {
  let deleted = false;
  await page.route("**/api/me", (route) => {
    if (route.request().method() === "DELETE") {
      deleted = true;
      return route.fulfill({ status: 204 });
    }
    return route.fulfill({ json: me });
  });

  await page.goto("/settings");
  await page.getByRole("button", { name: "Delete account" }).click();
  await page.getByRole("button", { name: "Confirm delete" }).click();

  await expect(page).toHaveURL("/login");
  expect(deleted).toBe(true);
});
```

- [ ] **Step 2: Run the e2e test**

```bash
cd web
npx playwright test tests/stream.spec.ts
```

Expected: PASS.

- [ ] **Step 3: Commit**

```bash
git add web/tests/stream.spec.ts
git commit -m "test: cover account deletion end to end"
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

- **Spec coverage:** §9 "Secrets and data" (account deletion cascades subscriptions/scores/feedback; shared articles remain) is Task 1 + Task 3. §12 "Integration tests" authorization isolation is Task 2 (with feeds/feedback isolation already covered in `FeedApiTest` and `FeedbackApiTest`). §13 Phase 4 items (retention, rate limits, CI, backups) were delivered in Phase 1.
- **Placeholder scan:** none.
- **Type consistency:** `UserRepository.delete(UUID)` / `UserService.delete(UUID)` used consistently; `DELETE /api/me` matches the frontend `api("/api/me", { method: "DELETE" })` call.
