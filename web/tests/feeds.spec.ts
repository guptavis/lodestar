import { expect, test } from "@playwright/test";

const me = {
  id: "00000000-0000-0000-0000-000000000001",
  email: "dev@lodestar.local",
  name: "Dev User",
  interestProfile: "distributed systems",
  onboarded: true,
  profileVersion: 1,
};

const addedFeed = {
  id: 7,
  feedUrl: "https://example.com/feed.xml",
  siteUrl: "https://example.com",
  title: "Example Feed",
  description: null,
  lastPolledAt: null,
  lastError: null,
  consecutiveFailures: 0,
  failing: false,
};

test("adds and removes a feed", async ({ page }) => {
  let feeds: unknown[] = [];
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/feeds", async (route) => {
    if (route.request().method() === "GET") {
      return route.fulfill({ json: feeds });
    }
    feeds = [addedFeed];
    return route.fulfill({ status: 201, json: addedFeed });
  });
  await page.route("**/api/feeds/*/subscription", async (route) => {
    feeds = [];
    return route.fulfill({ status: 204 });
  });

  await page.goto("/feeds");
  await page.getByLabel("Feed URL").fill("https://example.com/feed.xml");
  await page.getByRole("button", { name: "Add feed" }).click();

  await expect(page.getByText("https://example.com/feed.xml")).toBeVisible();
  await page.getByRole("button", { name: "Remove" }).click();
  await expect(page.getByText("https://example.com/feed.xml")).toBeHidden();
});
