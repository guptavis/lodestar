import { expect, test } from "@playwright/test";

const me = {
  id: "00000000-0000-0000-0000-000000000001",
  email: "dev@lodestar.local",
  name: "Dev User",
  interestProfile: "distributed systems",
  onboarded: true,
  profileVersion: 1,
};

const candidates = [
  {
    title: "Recommended Feed",
    feedUrl: "https://example.com/feed.xml",
    siteUrl: "https://example.com",
    reason: "Matches distributed systems",
    valid: true,
    error: null,
    sampleTitles: ["First item", "Second item"],
  },
  {
    title: "Broken Feed",
    feedUrl: "https://broken.example/rss",
    siteUrl: null,
    reason: "Looks relevant",
    valid: false,
    error: "Could not fetch or parse this feed",
    sampleTitles: [],
  },
];

test("discovers and subscribes to a feed", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/discovery", (route) => route.fulfill({ json: candidates }));
  let subscribed = false;
  await page.route("**/api/feeds", (route) => {
    if (route.request().method() === "POST") {
      subscribed = true;
      return route.fulfill({ status: 201, json: { id: 1 } });
    }
    return route.fulfill({ json: [] });
  });

  await page.goto("/discover");
  await page.getByRole("button", { name: "Find feeds for me" }).click();

  await expect(page.getByText("Recommended Feed")).toBeVisible();
  await expect(page.getByText("First item")).toBeVisible();
  await expect(page.getByText("Could not fetch or parse this feed")).toBeVisible();

  await page.getByRole("button", { name: "Subscribe" }).click();
  await expect(page.getByText("Subscribed")).toBeVisible();
  expect(subscribed).toBe(true);
});
