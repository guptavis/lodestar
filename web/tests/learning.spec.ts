import { expect, test } from "@playwright/test";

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

const item = {
  articleId: 1,
  feedId: 1,
  title: "First article",
  link: "https://example.com/1",
  source: "Example Feed",
  publishedAt: new Date().toISOString(),
  relevance: 91,
  summary: "A concise summary.",
  reason: "Matches your interests.",
  feedback: null,
};

const quiz = {
  articleId: 1,
  questions: [
    {
      id: 11,
      prompt: "What does the article say caching is?",
      options: ["A correctness problem", "A database", "A CSS trick", "A network"],
    },
    {
      id: 12,
      prompt: "What must invalidation preserve?",
      options: ["Colors", "TTL only", "Correctness", "Compression"],
    },
    {
      id: 13,
      prompt: "What should a reader remember?",
      options: ["One", "Two", "Three", "Correctness beats cleverness"],
    },
  ],
};

function mockOverview(page: import("@playwright/test").Page, dueCount = 2) {
  return page.route("**/api/learning/overview", (route) =>
    route.fulfill({ json: { dueCount, nextDueAt: null } }),
  );
}

test("renders the learning shell and Today with due reviews and fresh items", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page, 2);
  await page.route("**/api/items?**", (route) =>
    route.fulfill({ json: { items: [item], page: 0, size: 3, hasMore: false } }),
  );

  await page.goto("/");

  await expect(page.getByRole("heading", { name: "Today" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Review, 2 due" })).toBeVisible();
  await expect(page.getByText("2 questions due")).toBeVisible();
  await expect(page.getByRole("link", { name: "Start review" })).toHaveAttribute("href", "/review");
  await expect(page.getByRole("heading", { name: "First article" })).toBeVisible();
});

test("shows the mobile bottom navigation", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page, 0);
  await page.route("**/api/items?**", (route) =>
    route.fulfill({ json: { items: [], page: 0, size: 3, hasMore: false } }),
  );

  await page.goto("/");
  await expect(page.getByRole("link", { name: "Today" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Read", exact: true })).toBeVisible();
  await expect(page.getByRole("link", { name: "Review" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Learn" })).toBeVisible();
});

test("generates and answers recall questions on the article study page", async ({ page }) => {
  let answerBody: { selectedIndex: number } | null = null;
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page, 0);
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
  await page.route("**/api/items/1/quiz", (route) => {
    if (route.request().method() === "GET") {
      return route.fulfill({
        status: 404,
        contentType: "application/problem+json",
        json: { status: 404, title: "Not found", detail: "Quiz not found" },
      });
    }
    return route.fulfill({ json: quiz });
  });
  await page.route("**/api/learning/questions/11/answer", async (route) => {
    answerBody = JSON.parse(route.request().postData() ?? "{}");
    return route.fulfill({
      json: {
        correct: true,
        correctIndex: 0,
        explanation: "The summary calls it a correctness problem.",
        sourceExcerpt: "Caching is a correctness problem.",
        nextDueAt: new Date().toISOString(),
      },
    });
  });

  await page.goto("/articles/1");
  await expect(page.getByRole("heading", { name: "Caching as correctness" })).toBeVisible();
  await expect(page.getByText("Caching is a correctness problem.")).toBeVisible();

  await page.getByRole("tab", { name: "Recall" }).click();
  await page.getByRole("button", { name: "Check your recall" }).click();
  await expect(page.getByText("What does the article say caching is?")).toBeVisible();
  await page.getByRole("button", { name: "A correctness problem" }).click();
  await page.getByRole("button", { name: "Check answer" }).click();

  await expect(page.getByText("Correct", { exact: true })).toBeVisible();
  await expect(page.getByText("The summary calls it a correctness problem.")).toBeVisible();
  await expect(page.getByText("Caching is a correctness problem.").last()).toBeVisible();
  await expect(page.getByRole("button", { name: "Next question" })).toBeVisible();
  expect(answerBody).toEqual({ selectedIndex: 0 });
});

test("answers a review card and completes the session", async ({ page }) => {
  let answerBody: { selectedIndex: number } | null = null;
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page, 1);
  await page.route("**/api/review**", (route) =>
    route.fulfill({
      json: {
        dueCount: 1,
        nextDueAt: null,
        cards: [
          {
            questionId: 11,
            prompt: "What does the article say caching is?",
            options: ["A correctness problem", "A database", "A CSS trick", "A network"],
            sourceTitle: "Caching as correctness",
            sourceUrl: "https://example.com/1",
            articleId: 1,
            dueAt: new Date().toISOString(),
          },
        ],
      },
    }),
  );
  await page.route("**/api/learning/questions/11/answer", async (route) => {
    answerBody = JSON.parse(route.request().postData() ?? "{}");
    return route.fulfill({
      json: {
        correct: false,
        correctIndex: 1,
        explanation: "Invalidation must preserve correctness.",
        sourceExcerpt: "Caching is a correctness problem.",
        nextDueAt: new Date().toISOString(),
      },
    });
  });

  await page.goto("/review");
  await expect(page.getByRole("heading", { name: "Review" })).toBeVisible();
  await expect(page.getByText("What does the article say caching is?")).toBeVisible();
  await page.getByRole("button", { name: "A database" }).click();
  await page.getByRole("button", { name: "Check answer" }).click();

  await expect(page.getByText("Not quite")).toBeVisible();
  await expect(page.getByText("Invalidation must preserve correctness.")).toBeVisible();
  expect(answerBody).toEqual({ selectedIndex: 1 });
  await page.getByRole("button", { name: "Next question" }).click();
  await expect(page.getByRole("heading", { name: "Review complete" })).toBeVisible();
});

test("shows an empty review state when nothing is due", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await mockOverview(page, 0);
  await page.route("**/api/review**", (route) =>
    route.fulfill({ json: { dueCount: 0, nextDueAt: null, cards: [] } }),
  );

  await page.goto("/review");
  await expect(page.getByRole("heading", { name: "Nothing due right now" })).toBeVisible();
});
