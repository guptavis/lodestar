import { expect, test } from "@playwright/test";

const me = {
  id: "00000000-0000-0000-0000-000000000001",
  email: "dev@lodestar.local",
  name: "Dev User",
  interestProfile: "distributed systems and Java internals",
  onboarded: true,
  profileVersion: 2,
};

const feed = {
  id: 1,
  feedUrl: "https://example.com/feed.xml",
  siteUrl: "https://example.com",
  title: "Example Feed",
  description: null,
  lastPolledAt: null,
  lastError: null,
  consecutiveFailures: 0,
  failing: false,
};

function item(id: number, title: string, relevance: number) {
  return {
    articleId: id,
    feedId: 1,
    title,
    link: `https://example.com/${id}`,
    source: "Example Feed",
    publishedAt: new Date().toISOString(),
    relevance,
    summary: "A concise two-sentence summary of the article.",
    reason: "Matches the interest profile.",
    feedback: null,
  };
}

test("renders ranked cards and loads more on click", async ({ page }) => {
  const requested: string[] = [];
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/feeds", (route) => route.fulfill({ json: [feed] }));
  await page.route("**/api/items**", (route) => {
    const url = new URL(route.request().url());
    requested.push(url.toString());
    const pageNumber = url.searchParams.get("page");
    return route.fulfill({
      json: pageNumber === "0"
        ? { items: [item(1, "First article", 91), item(2, "Second article", 70)], page: 0, size: 20, hasMore: true }
        : { items: [item(3, "Third article", 60)], page: 1, size: 20, hasMore: false },
    });
  });

  await page.goto("/stream");
  await expect(page.getByRole("heading", { name: "First article" })).toBeVisible();
  await expect(page.getByText("91", { exact: true })).toBeVisible();
  await expect(page.getByText("A concise two-sentence summary of the article.").first()).toBeVisible();

  await page.getByRole("button", { name: "Load more" }).click();
  await expect(page.getByRole("heading", { name: "Third article" })).toBeVisible({ timeout: 5000 });
  expect(requested.some((url) => url.includes("page=1"))).toBe(true);
});

test("filters are encoded in the URL", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/feeds", (route) => route.fulfill({ json: [feed] }));
  await page.route("**/api/items**", (route) => route.fulfill({
    json: { items: [], page: 0, size: 20, hasMore: false },
  }));

  await page.goto("/stream");
  await page.getByRole("button", { name: "80+" }).click();

  await expect(page).toHaveURL(/minScore=80/);
  await expect(page.getByText("Nothing here yet")).toBeVisible();
});

test("does not refetch infinitely with a saved date window", async ({ page }) => {
  await page.addInitScript(() => {
    localStorage.setItem(
      "lodestar.filters",
      JSON.stringify({ minScore: 40, feedId: null, dateWindow: "24" }),
    );
  });

  let requests = 0;
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/feeds", (route) => route.fulfill({ json: [feed] }));
  await page.route("**/api/items**", (route) => {
    requests += 1;
    return route.fulfill({ json: { items: [], page: 0, size: 20, hasMore: false } });
  });

  await page.goto("/stream");
  await page.waitForTimeout(1500);

  expect(requests).toBeLessThanOrEqual(3);
});

test("settings saves the interest profile", async ({ page }) => {
  let saved = "";
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/learning/overview", (route) =>
    route.fulfill({ json: { dueCount: 0, nextDueAt: null, weakSpotCount: 0 } }),
  );
  await page.route("**/api/memory", (route) =>
    route.fulfill({
      json: {
        settings: {
          enabled: true,
          learnFromFeedback: true,
          learnFromReading: true,
          learnFromChat: true,
          learnFromReview: true,
          weeklyReflection: true,
        },
        items: [],
        lastConsolidatedAt: null,
      },
    }),
  );
  await page.route("**/api/profile", async (route) => {
    saved = JSON.parse(route.request().postData() ?? "{}").interestProfile;
    await route.fulfill({ json: { ...me, interestProfile: saved, profileVersion: 3 } });
  });

  await page.goto("/settings");
  const textarea = page.getByLabel("Your interests");
  await expect(textarea).toHaveValue("distributed systems and Java internals");
  await textarea.fill("database storage engines and developer tooling");
  await page.getByRole("button", { name: "Save interests" }).click();

  await expect(page.getByText(/Saved\. Your stream will refill/)).toBeVisible();
  expect(saved).toBe("database storage engines and developer tooling");
});

test("ignores a stale in-flight response after a filter change", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/feeds", (route) => route.fulfill({ json: [feed] }));

  let releasePage1!: () => void;
  const page1Gate = new Promise<void>((resolve) => { releasePage1 = resolve; });
  let page1Started = false;

  await page.route("**/api/items**", async (route) => {
    const url = new URL(route.request().url());
    const pageNumber = url.searchParams.get("page");
    const minScore = url.searchParams.get("minScore");
    if (minScore === "80") {
      return route.fulfill({ json: { items: [], page: 0, size: 20, hasMore: false } });
    }
    if (pageNumber === "0") {
      return route.fulfill({
        json: { items: [item(1, "First article", 91), item(2, "Second article", 70)], page: 0, size: 20, hasMore: true },
      });
    }
    page1Started = true;
    await page1Gate;
    return route.fulfill({
      json: { items: [item(3, "Stale article", 60)], page: 1, size: 20, hasMore: false },
    });
  });

  await page.goto("/stream");
  await expect(page.getByRole("heading", { name: "First article" })).toBeVisible();

  await page.getByRole("button", { name: "Load more" }).click();
  await expect.poll(() => page1Started).toBe(true);

  await page.getByRole("button", { name: "80+" }).click();
  await expect(page.getByText("Nothing here yet")).toBeVisible();

  releasePage1();

  await page.waitForTimeout(500);
  await expect(page.getByRole("heading", { name: "Stale article" })).toHaveCount(0);
  await expect(page.getByText("Nothing here yet")).toBeVisible();
});

test("likes, dislikes, and hides items", async ({ page }) => {
  const actions: { id: string; action: string }[] = [];
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/feeds", (route) => route.fulfill({ json: [feed] }));
  await page.route("**/api/items?**", (route) => route.fulfill({
    json: {
      items: [item(1, "First article", 91), item(2, "Second article", 70), item(3, "Third article", 55)],
      page: 0,
      size: 20,
      hasMore: false,
    },
  }));
  await page.route("**/api/items/*/feedback", async (route) => {
    const url = new URL(route.request().url());
    actions.push({
      id: url.pathname.split("/").at(-2) ?? "",
      action: JSON.parse(route.request().postData() ?? "{}").action,
    });
    return route.fulfill({ status: 204 });
  });

  await page.goto("/stream");
  await expect(page.getByRole("heading", { name: "First article" })).toBeVisible();

  await page.getByRole("button", { name: "Like" }).first().click();
  await expect(page.getByRole("button", { name: "Liked" })).toBeVisible();

  await page.getByRole("button", { name: "Dislike" }).nth(1).click();
  await expect(page.getByRole("heading", { name: "Second article" })).toBeHidden();

  await page.getByRole("button", { name: "Hide" }).last().click();
  await expect(page.getByRole("heading", { name: "Third article" })).toBeHidden();

  expect(actions).toEqual([
    { id: "1", action: "like" },
    { id: "2", action: "dislike" },
    { id: "3", action: "hide" },
  ]);
});

test("dedupes items repeated across pages", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/feeds", (route) => route.fulfill({ json: [feed] }));
  await page.route("**/api/items**", (route) => {
    const pageNumber = new URL(route.request().url()).searchParams.get("page");
    return route.fulfill({
      json: pageNumber === "0"
        ? { items: [item(1, "First article", 91)], page: 0, size: 20, hasMore: true }
        : { items: [item(1, "First article", 91), item(2, "Second article", 70)], page: 1, size: 20, hasMore: false },
    });
  });

  await page.goto("/stream");
  await expect(page.getByRole("heading", { name: "First article" })).toBeVisible();
  await page.getByRole("button", { name: "Load more" }).click();
  await expect(page.getByRole("heading", { name: "Second article" })).toBeVisible({ timeout: 5000 });
  await expect(page.getByRole("heading", { name: "First article" })).toHaveCount(1);
});

test("summarizes an article in a drawer", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/feeds", (route) => route.fulfill({ json: [feed] }));
  await page.route("**/api/items?**", (route) => route.fulfill({
    json: { items: [item(1, "First article", 91)], page: 0, size: 20, hasMore: false },
  }));
  await page.route("**/api/items/*/chat", (route) => route.fulfill({ json: [] }));
  await page.route("**/api/items/*/summary", (route) => route.fulfill({
    contentType: "application/x-ndjson",
    body: '{"delta":"The key idea.\\n- insight one\\n- insight two"}\n{"done":true}\n',
  }));

  await page.goto("/stream");
  await page.getByRole("button", { name: "Summarize" }).click();

  await expect(page.getByText("Summary", { exact: true })).toBeVisible();
  await expect(page.getByText("insight one")).toBeVisible();

  await page.getByRole("button", { name: "Close" }).click();
  await expect(page.getByText("Summary", { exact: true })).toBeHidden();
});
