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

  await page.goto("/stream");
  await page.getByRole("button", { name: "Summarize" }).click();

  await expect(page.getByText("The key idea.")).toBeVisible();
  await expect(page.getByRole("tab", { name: "Summary" })).toHaveAttribute("aria-selected", "true");
  await expect(page.getByText("A prior answer.")).toBeHidden();

  await page.getByRole("tab", { name: "Discuss" }).click();
  await expect(page.getByText("A prior answer.")).toBeVisible();

  await page.getByPlaceholder("Ask about this article…").fill("What is it about?");
  await page.getByRole("button", { name: "Send" }).click();

  const question = page.getByText("What is it about?").last();
  await expect(question).toBeVisible();
  await expect(question).toHaveCSS("color", "rgb(255, 255, 255)");

  await expect(page.getByText("The answer.")).toBeVisible();

  await page.getByRole("tab", { name: "Summary" }).click();
  await expect(page.getByText("The key idea.")).toBeVisible();
});

test("renders summary chunks while streaming", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/feeds", (route) => route.fulfill({ json: [feed] }));
  await page.route("**/api/items?**", (route) => route.fulfill({
    json: { items: [item(1, "First article", 91)], page: 0, size: 20, hasMore: false },
  }));
  await page.route("**/api/items/*/chat", (route) => route.fulfill({ json: [] }));
  await page.addInitScript(() => {
    const originalFetch = window.fetch.bind(window);
    window.fetch = async (input, init) => {
      const url =
        typeof input === "string"
          ? input
          : input instanceof Request
            ? input.url
            : String(input);
      if (url.includes("/api/items/1/summary")) {
        const encoder = new TextEncoder();
        const stream = new ReadableStream({
          async start(controller) {
            controller.enqueue(encoder.encode('{"delta":"First chunk."}\n'));
            await new Promise<void>((resolve) => {
              (window as unknown as { __releaseSummary?: () => void }).__releaseSummary = resolve;
            });
            controller.enqueue(encoder.encode('{"delta":" Second chunk."}\n{"done":true}\n'));
            controller.close();
          },
        });
        return new Response(stream, {
          status: 200,
          headers: { "Content-Type": "application/x-ndjson" },
        });
      }
      return originalFetch(input, init);
    };
  });

  await page.goto("/stream");
  await page.getByRole("button", { name: "Summarize" }).click();

  await expect(page.getByText("First chunk.")).toBeVisible();
  await page.evaluate(() => {
    (window as unknown as { __releaseSummary?: () => void }).__releaseSummary?.();
  });
  await expect(page.getByText("Second chunk.")).toBeVisible();
});
