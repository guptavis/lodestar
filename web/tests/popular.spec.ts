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

test("renders popular stories", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ json: me }));
  await page.route("**/api/popular", (route) =>
    route.fulfill({
      json: [
        {
          title: "A great article",
          url: "https://example.com/post",
          score: 120,
          comments: 45,
          domain: "example.com",
          submittedAt: new Date(Date.now() - 3 * 3_600_000).toISOString(),
        },
        {
          title: "Another story",
          url: "https://example.org/2",
          score: 88,
          comments: 12,
          domain: "example.org",
          submittedAt: new Date(Date.now() - 26 * 3_600_000).toISOString(),
        },
      ],
    }),
  );

  await page.goto("/popular");

  await expect(page.getByRole("link", { name: "A great article" })).toBeVisible();
  await expect(page.getByText("▲ 120")).toBeVisible();
  await expect(page.getByText("45 comments")).toBeVisible();
  await expect(page.getByText("3h ago")).toBeVisible();
});
