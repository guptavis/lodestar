import { expect, test, type Page } from "@playwright/test";

const me = {
  id: "00000000-0000-0000-0000-000000000001",
  email: "dev@lodestar.local",
  name: "Dev User",
  interestProfile: "distributed systems and Java internals",
  onboarded: true,
  profileVersion: 2,
  likedThemes: [],
  dislikedThemes: [],
};

const synthesis = {
  headline: "Caching and correctness",
  overview: "You spent the week connecting cache freshness to correctness.",
  themes: [
    { title: "Correctness first", summary: "A cache is right before it is fast." },
    { title: "Invalidation", summary: "Every cache needs a rule for stale entries." },
  ],
  connections: ["Fast reads depend on agreeing what stale data means."],
  nextQuestion: "When would you recompute instead of cache?",
};

const freshSynthesis = {
  ...synthesis,
  headline: "Consistency under load",
  overview: "New reviews connected invalidation with system design.",
};

function mockOverview(page: Page, dueCount = 0) {
  return page.route("**/api/learning/overview", (route) =>
    route.fulfill({ json: { dueCount, nextDueAt: null } }),
  );
}

test("shows the empty weekly synthesis state", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await page.route("**/api/learning/weekly", (route) =>
    route.fulfill({
      json: {
        weekStart: "2026-12-21",
        state: "empty",
        sourceCount: 0,
        articleCount: 0,
        reviewCount: 0,
        generatedAt: null,
        synthesis: null,
      },
    }),
  );

  await page.goto("/learn");

  await expect(page.getByRole("heading", { name: "Learn", exact: true })).toBeVisible();
  await expect(page.getByRole("heading", { name: "This week" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "No learning activity yet" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Open stream" })).toHaveAttribute("href", "/stream");
});

test("generates a weekly synthesis when activity is ready", async ({ page }) => {
  let posts = 0;
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await page.route("**/api/learning/weekly", (route) => {
    if (route.request().method() === "POST") {
      posts += 1;
      return route.fulfill({
        json: {
          weekStart: "2026-12-21",
          state: "ready",
          sourceCount: 3,
          articleCount: 2,
          reviewCount: 1,
          generatedAt: new Date().toISOString(),
          synthesis,
        },
      });
    }
    return route.fulfill({
      json: {
        weekStart: "2026-12-21",
        state: "ready",
        sourceCount: 3,
        articleCount: 2,
        reviewCount: 1,
        generatedAt: null,
        synthesis: null,
      },
    });
  });

  await page.goto("/learn");

  await expect(page.getByRole("heading", { name: "Your week is ready to synthesize" })).toBeVisible();
  await page.getByRole("button", { name: "Generate synthesis" }).click();

  await expect(page.getByRole("heading", { name: "Caching and correctness" })).toBeVisible();
  await expect(page.getByText("You spent the week connecting cache freshness to correctness.")).toBeVisible();
  await expect(page.getByText("Correctness first")).toBeVisible();
  await expect(page.getByText("Fast reads depend on agreeing what stale data means.")).toBeVisible();
  await expect(page.getByText("When would you recompute instead of cache?")).toBeVisible();
  expect(posts).toBe(1);
});

test("offers to refresh a stale weekly synthesis", async ({ page }) => {
  let posts = 0;
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await page.route("**/api/learning/weekly", (route) => {
    if (route.request().method() === "POST") {
      posts += 1;
      return route.fulfill({
        json: {
          weekStart: "2026-12-21",
          state: "ready",
          sourceCount: 4,
          articleCount: 2,
          reviewCount: 2,
          generatedAt: new Date().toISOString(),
          synthesis: freshSynthesis,
        },
      });
    }
    return route.fulfill({
      json: {
        weekStart: "2026-12-21",
        state: "stale",
        sourceCount: 4,
        articleCount: 2,
        reviewCount: 2,
        generatedAt: new Date().toISOString(),
        synthesis,
      },
    });
  });

  await page.goto("/learn");

  await expect(page.getByRole("heading", { name: "Caching and correctness" })).toBeVisible();
  await expect(page.getByText("New activity since this synthesis was generated.")).toBeVisible();
  await page.getByRole("button", { name: "Refresh synthesis" }).click();

  await expect(page.getByRole("heading", { name: "Consistency under load" })).toBeVisible();
  await expect(page.getByText("New activity since this synthesis was generated.")).toBeHidden();
  expect(posts).toBe(1);
});

test("previews the weekly synthesis on Today", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await page.route("**/api/items?**", (route) =>
    route.fulfill({ json: { items: [], page: 0, size: 3, hasMore: false } }),
  );
  await page.route("**/api/learning/weekly", (route) =>
    route.fulfill({
      json: {
        weekStart: "2026-12-21",
        state: "ready",
        sourceCount: 3,
        articleCount: 2,
        reviewCount: 1,
        generatedAt: new Date().toISOString(),
        synthesis,
      },
    }),
  );

  await page.goto("/");

  await expect(page.getByRole("heading", { name: "Today" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Caching and correctness" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Open weekly synthesis" })).toHaveAttribute(
    "href",
    "/learn",
  );
});
