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

test("summarizes and chats in the drawer", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/feeds", (route) => route.fulfill({ json: [feed] }));
  await page.route("**/api/items?**", (route) => route.fulfill({
    json: { items: [item(1, "First article", 91)], page: 0, size: 20, hasMore: false },
  }));
  await page.route("**/api/items/*/summary", (route) => route.fulfill({
    contentType: "application/x-ndjson",
    body: '{"delta":"The key idea."}\n{"done":true}\n',
  }));
  await page.route("**/api/items/*/chat", (route) => {
    if (route.request().method() === "GET") {
      return route.fulfill({ json: [{ role: "assistant", content: "A prior answer." }] });
    }
    return route.fulfill({
      contentType: "application/x-ndjson",
      body: '{"delta":"The answer."}\n{"done":true}\n',
    });
  });

  await page.goto("/");
  await page.getByRole("button", { name: "Summarize" }).click();

  await expect(page.getByText("The key idea.")).toBeVisible();
  await expect(page.getByRole("tab", { name: "Summary" })).toHaveAttribute("aria-selected", "true");
  await expect(page.getByText("A prior answer.")).toBeHidden();

  await page.getByRole("tab", { name: "Chat" }).click();
  await expect(page.getByText("A prior answer.")).toBeVisible();

  await page.getByPlaceholder("Ask about this article…").fill("What is it about?");
  await page.getByRole("button", { name: "Send" }).click();

  await expect(page.getByText("The answer.")).toBeVisible();

  await page.getByRole("tab", { name: "Summary" }).click();
  await expect(page.getByText("The key idea.")).toBeVisible();
});
