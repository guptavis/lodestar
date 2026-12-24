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

const health = {
  weakSpotCount: 2,
  counts: { needsWork: 2, building: 1, solid: 2 },
  weakAreas: [
    {
      articleId: 1,
      title: "Caching as correctness",
      masteryLevel: "NEEDS_WORK",
      weakCount: 2,
      questionCount: 3,
    },
  ],
};

const reviewCard = {
  questionId: 11,
  prompt: "What does the article say caching is?",
  options: ["A correctness problem", "A database", "A CSS trick", "A network"],
  sourceTitle: "Caching as correctness",
  sourceUrl: "https://example.com/1",
  articleId: 1,
  dueAt: new Date(Date.now() - 60_000).toISOString(),
  masteryLevel: "NEEDS_WORK",
};

const practiceCard = {
  ...reviewCard,
  dueAt: new Date(Date.now() + 86_400_000).toISOString(),
};

function mockOverview(page: Page, dueCount = 0, weakSpotCount = 2) {
  return page.route("**/api/learning/overview", (route) =>
    route.fulfill({ json: { dueCount, nextDueAt: null, weakSpotCount } }),
  );
}

function mockEmptyLearn(page: Page) {
  return Promise.all([
    page.route("**/api/learning/weekly", (route) =>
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
    ),
    page.route("**/api/tracks", (route) => route.fulfill({ json: [] })),
  ]);
}

test("shows recall health on Learn and starts weak-spot practice", async ({ page }) => {
  let practiceAnswerBody: { selectedIndex: number; practice: boolean } | null = null;
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page);
  await mockEmptyLearn(page);
  await page.route("**/api/learning/recall-health", (route) =>
    route.fulfill({ json: health }),
  );
  await page.route("**/api/review**", (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith("/practice")) {
      return route.fulfill({ json: { weakSpotCount: 2, cards: [practiceCard] } });
    }
    return route.fulfill({ json: { dueCount: 0, nextDueAt: null, cards: [] } });
  });
  await page.route("**/api/learning/questions/11/answer", async (route) => {
    practiceAnswerBody = JSON.parse(route.request().postData() ?? "{}");
    return route.fulfill({
      json: {
        correct: true,
        correctIndex: 0,
        explanation: "The summary calls it a correctness problem.",
        sourceExcerpt: "Caching is a correctness problem.",
        nextDueAt: practiceCard.dueAt,
        masteryLevel: "BUILDING",
      },
    });
  });

  await page.goto("/learn");

  await expect(page.getByRole("heading", { name: "Recall health" })).toBeVisible();
  await expect(page.getByText("Caching as correctness")).toBeVisible();
  await expect(page.getByText("2 of 3 questions need work")).toBeVisible();
  await page.getByRole("link", { name: "Practice weak spots" }).click();

  await expect(page).toHaveURL(/\/review\?mode=practice$/);
  await expect(page.getByRole("heading", { name: "Practice weak spots" })).toBeVisible();
  await expect(page.getByText(/review schedule stays unchanged/i)).toBeVisible();
  await expect(page.getByText("What does the article say caching is?")).toBeVisible();

  await page.getByRole("button", { name: "A correctness problem" }).click();
  await page.getByRole("button", { name: "Check answer" }).click();

  expect(practiceAnswerBody).toEqual({ selectedIndex: 0, practice: true });
  await expect(page.getByText("Mastery: Building")).toBeVisible();
  await page.getByRole("button", { name: "Next question" }).click();

  await expect(page.getByRole("heading", { name: "Practice complete" })).toBeVisible();
  await expect(page.getByText(/review schedule is unchanged/i)).toBeVisible();
});

test("shows weak areas and practice entry on Review", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page, 1);
  await page.route("**/api/learning/recall-health", (route) =>
    route.fulfill({ json: health }),
  );
  await page.route("**/api/review**", (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith("/practice")) {
      return route.fulfill({ json: { weakSpotCount: 2, cards: [practiceCard] } });
    }
    return route.fulfill({
      json: { dueCount: 1, nextDueAt: null, cards: [reviewCard] },
    });
  });

  await page.goto("/review");

  await expect(page.getByRole("heading", { name: "Review", exact: true })).toBeVisible();
  await expect(page.getByText("Needs work")).toBeVisible();
  await expect(page.getByText("Caching as correctness", { exact: true })).toBeVisible();
  await expect(page.getByText("2 of 3 questions need work")).toBeVisible();
  await page.getByRole("button", { name: "Practice 2 weak spots" }).click();
  await expect(page.getByRole("heading", { name: "Practice weak spots" })).toBeVisible();
});

test("offers weak-spot practice on Today when caught up", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page, 0, 2);
  await mockEmptyLearn(page);
  await page.route("**/api/items?**", (route) =>
    route.fulfill({ json: { items: [], page: 0, size: 3, hasMore: false } }),
  );

  await page.goto("/");

  await expect(page.getByText(/2 weak spots are ready to practice/i)).toBeVisible();
  await expect(page.getByRole("link", { name: "Practice weak spots" })).toHaveAttribute(
    "href",
    "/review?mode=practice",
  );
});

test("shows updated mastery after answering article recall", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page, 0, 0);
  await page.route("**/api/items/1", (route) =>
    route.fulfill({
      json: {
        articleId: 1,
        title: "Caching as correctness",
        link: "https://example.com/1",
        source: "Example Feed",
        publishedAt: new Date().toISOString(),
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
  await page.route("**/api/items/1/quiz", (route) =>
    route.fulfill({
      json: {
        articleId: 1,
        questions: [
          {
            id: 11,
            prompt: "What does the article say caching is?",
            options: ["A correctness problem", "A database", "A CSS trick", "A network"],
          },
        ],
      },
    }),
  );
  await page.route("**/api/learning/questions/11/answer", (route) =>
    route.fulfill({
      json: {
        correct: true,
        correctIndex: 0,
        explanation: "The summary calls it a correctness problem.",
        sourceExcerpt: "Caching is a correctness problem.",
        nextDueAt: new Date().toISOString(),
        masteryLevel: "BUILDING",
      },
    }),
  );

  await page.goto("/articles/1");
  await page.getByRole("tab", { name: "Recall" }).click();
  await page.getByRole("button", { name: "A correctness problem" }).click();
  await page.getByRole("button", { name: "Check answer" }).click();

  await expect(page.getByText("Mastery: Building")).toBeVisible();
});
