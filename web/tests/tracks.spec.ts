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

const weeklyEmpty = {
  weekStart: "2026-12-21",
  state: "empty",
  sourceCount: 0,
  articleCount: 0,
  reviewCount: 0,
  generatedAt: null,
  synthesis: null,
};

const itemOne = {
  id: 21,
  articleId: 1,
  title: "Caching as correctness",
  link: "https://example.com/1",
  source: "Learning Feed",
  completedAt: null,
  createdAt: "2026-12-21T10:00:00.000Z",
};

const itemTwo = {
  id: 22,
  articleId: 2,
  title: "Invalidation rules",
  link: "https://example.com/2",
  source: "Learning Feed",
  completedAt: "2026-12-22T10:00:00.000Z",
  createdAt: "2026-12-21T10:05:00.000Z",
};

const trackSummary = {
  id: 7,
  title: "Systems thinking",
  goal: "Understand caches",
  itemCount: 2,
  completedCount: 1,
  nextItem: itemOne,
  createdAt: "2026-12-20T10:00:00.000Z",
  updatedAt: "2026-12-22T10:00:00.000Z",
};

const trackDetail = {
  id: 7,
  title: "Systems thinking",
  goal: "Understand caches",
  items: [itemOne, itemTwo],
  createdAt: "2026-12-20T10:00:00.000Z",
  updatedAt: "2026-12-22T10:00:00.000Z",
};

function mockOverview(page: Page) {
  return page.route("**/api/learning/overview", (route) =>
    route.fulfill({ json: { dueCount: 0, nextDueAt: null } }),
  );
}

function mockWeeklyEmpty(page: Page) {
  return page.route("**/api/learning/weekly", (route) =>
    route.fulfill({ json: weeklyEmpty }),
  );
}

test("lists tracks and creates a new track from Learn", async ({ page }) => {
  let postBody: { title: string; goal: string | null } | null = null;
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await mockWeeklyEmpty(page);
  await page.route("**/api/tracks", (route) => {
    if (route.request().method() === "POST") {
      postBody = JSON.parse(route.request().postData() ?? "{}");
      return route.fulfill({
        status: 201,
        json: {
          id: 12,
          title: postBody?.title,
          goal: postBody?.goal,
          items: [],
          createdAt: "2026-12-24T10:00:00.000Z",
          updatedAt: "2026-12-24T10:00:00.000Z",
        },
      });
    }
    return route.fulfill({ json: [trackSummary] });
  });

  await page.goto("/learn");

  await expect(page.getByRole("heading", { name: "Tracks" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Systems thinking" })).toBeVisible();
  await expect(page.getByText("1 of 2 complete")).toBeVisible();
  await expect(page.getByRole("link", { name: "Open track Systems thinking" })).toHaveAttribute(
    "href",
    "/tracks/7",
  );

  await page.getByLabel("Track title").fill("Caching deep dive");
  await page.getByLabel("Goal (optional)").fill("Understand caching");
  await page.getByRole("button", { name: "Create track" }).click();

  await expect(page.getByRole("heading", { name: "Caching deep dive" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Open track Caching deep dive" })).toHaveAttribute(
    "href",
    "/tracks/12",
  );
  expect(postBody).toEqual({ title: "Caching deep dive", goal: "Understand caching" });
});

test("shows an empty tracks state", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await mockWeeklyEmpty(page);
  await page.route("**/api/tracks", (route) => route.fulfill({ json: [] }));

  await page.goto("/learn");

  await expect(page.getByRole("heading", { name: "No tracks yet" })).toBeVisible();
  await expect(page.getByLabel("Track title")).toBeVisible();
});

test("completes and removes track items on the track page", async ({ page }) => {
  let completionBody: { completed: boolean } | null = null;
  let removed = false;
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await page.route("**/api/tracks/7", (route) => route.fulfill({ json: trackDetail }));
  await page.route("**/api/tracks/7/items/21", async (route) => {
    completionBody = JSON.parse(route.request().postData() ?? "{}");
    return route.fulfill({
      json: { ...itemOne, completedAt: "2026-12-24T11:00:00.000Z" },
    });
  });
  await page.route("**/api/tracks/7/items/22", (route) => {
    removed = true;
    return route.fulfill({ status: 204 });
  });

  await page.goto("/tracks/7");

  await expect(page.getByRole("heading", { name: "Systems thinking" })).toBeVisible();
  await expect(page.getByText("Understand caches")).toBeVisible();
  await page.getByRole("checkbox", { name: "Mark Caching as correctness complete" }).click();
  expect(completionBody).toEqual({ completed: true });
  await expect(
    page.getByRole("checkbox", { name: "Mark Caching as correctness incomplete" }),
  ).toBeVisible();

  await page.getByRole("button", { name: "Remove Invalidation rules" }).click();
  await expect(page.getByRole("heading", { name: "Invalidation rules" })).toBeHidden();
  expect(removed).toBe(true);
});

test("fetches suggestions and adds one to the track", async ({ page }) => {
  let addedBody: { articleId: number } | null = null;
  const suggestion = {
    articleId: 3,
    title: "Consistency under load",
    link: "https://example.com/3",
    source: "Learning Feed",
    publishedAt: "2026-12-23T10:00:00.000Z",
    relevance: 88,
    summary: "A summary of consistency tradeoffs.",
    reason: "Builds directly on invalidation.",
  };
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await page.route("**/api/tracks/7", (route) =>
    route.fulfill({
      json: { ...trackDetail, items: [itemOne, itemTwo] },
    }),
  );
  await page.route("**/api/tracks/7/suggestions", (route) =>
    route.fulfill({ json: [suggestion] }),
  );
  await page.route("**/api/tracks/7/items", (route) => {
    if (route.request().method() === "POST") {
      addedBody = JSON.parse(route.request().postData() ?? "{}");
      return route.fulfill({
        status: 201,
        json: {
          id: 23,
          articleId: 3,
          title: "Consistency under load",
          link: "https://example.com/3",
          source: "Learning Feed",
          completedAt: null,
          createdAt: "2026-12-24T11:00:00.000Z",
        },
      });
    }
    return route.continue();
  });

  await page.goto("/tracks/7");
  await page.getByRole("button", { name: "Suggest articles" }).click();

  await expect(page.getByText("Builds directly on invalidation.")).toBeVisible();
  await page.getByRole("button", { name: "Add Consistency under load to track" }).click();

  expect(addedBody).toEqual({ articleId: 3 });
  await expect(page.getByRole("heading", { name: "Consistency under load" })).toBeVisible();
});

test("deletes a track and returns to Learn", async ({ page }) => {
  let deleted = false;
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await page.route("**/api/learning/weekly", (route) => route.fulfill({ json: weeklyEmpty }));
  await page.route("**/api/tracks/7", (route) => {
    if (route.request().method() === "DELETE") {
      deleted = true;
      return route.fulfill({ status: 204 });
    }
    return route.fulfill({ json: trackDetail });
  });
  await page.route("**/api/tracks", (route) => route.fulfill({ json: [] }));

  await page.goto("/tracks/7");
  await page.getByRole("button", { name: "Delete track" }).click();
  await page.getByRole("button", { name: "Delete permanently" }).click();

  await expect(page).toHaveURL(/\/learn$/);
  expect(deleted).toBe(true);
  await expect(page.getByRole("heading", { name: "Learn", exact: true })).toBeVisible();
});

test("adds an article to a track from the article study page", async ({ page }) => {
  let addedBody: { articleId: number } | null = null;
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await page.route("**/api/tracks", (route) => route.fulfill({ json: [trackSummary] }));
  await page.route("**/api/items/1", (route) =>
    route.fulfill({
      json: {
        articleId: 1,
        title: "Caching as correctness",
        link: "https://example.com/1",
        source: "Learning Feed",
        publishedAt: "2026-12-21T10:00:00.000Z",
      },
    }),
  );
  await page.route("**/api/items/1/summary", (route) =>
    route.fulfill({
      contentType: "application/x-ndjson",
      body: '{"delta":"Caching is a correctness problem."}\n{"done":true}\n',
    }),
  );
  await page.route("**/api/items/1/chat", (route) => route.fulfill({ json: [] }));
  await page.route("**/api/tracks/7/items", (route) => {
    addedBody = JSON.parse(route.request().postData() ?? "{}");
    return route.fulfill({
      status: 201,
      json: {
        id: 31,
        articleId: 1,
        title: "Caching as correctness",
        link: "https://example.com/1",
        source: "Learning Feed",
        completedAt: null,
        createdAt: "2026-12-24T11:00:00.000Z",
      },
    });
  });

  await page.goto("/articles/1");
  await expect(page.getByRole("heading", { name: "Caching as correctness" })).toBeVisible();

  await page.getByLabel("Add to track").selectOption("7");
  await page.getByRole("button", { name: "Add to track" }).click();

  expect(addedBody).toEqual({ articleId: 1 });
  await expect(page.getByText("Added to Systems thinking.")).toBeVisible();
  await expect(page.getByRole("link", { name: "View track" })).toHaveAttribute(
    "href",
    "/tracks/7",
  );
});

test("shows the next track item on Today", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await page.route("**/api/learning/weekly", (route) => route.fulfill({ json: weeklyEmpty }));
  await page.route("**/api/items?**", (route) =>
    route.fulfill({ json: { items: [], page: 0, size: 3, hasMore: false } }),
  );
  await page.route("**/api/tracks", (route) => route.fulfill({ json: [trackSummary] }));

  await page.goto("/");

  await expect(page.getByRole("heading", { name: "Next up" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Caching as correctness" })).toBeVisible();
  await expect(page.getByText("Systems thinking")).toBeVisible();
  await expect(page.getByRole("link", { name: "Continue track" })).toHaveAttribute(
    "href",
    "/tracks/7",
  );
});
