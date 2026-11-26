import { expect, test } from "@playwright/test";

test("login links to Google OAuth through the backend", async ({ page }) => {
  await page.goto("/login");
  await expect(page.getByRole("link", { name: "Continue with Google" }))
    .toHaveAttribute("href", "/oauth2/authorization/google");
});

test("onboarding saves the interest profile and redirects home", async ({ page }) => {
  let onboarded = false;
  let saved = "";

  await page.route("**/api/me", (route) =>
    route.fulfill({
      json: {
        id: "00000000-0000-0000-0000-000000000001",
        email: "dev@lodestar.local",
        name: "Dev User",
        interestProfile: onboarded ? saved : null,
        onboarded,
        profileVersion: onboarded ? 2 : 1,
      },
    }));

  await page.route("**/api/profile", async (route) => {
    saved = JSON.parse(route.request().postData() ?? "{}").interestProfile;
    onboarded = true;
    await route.fulfill({
      json: {
        id: "00000000-0000-0000-0000-000000000001",
        email: "dev@lodestar.local",
        name: "Dev User",
        interestProfile: saved,
        onboarded: true,
        profileVersion: 2,
      },
    });
  });

  await page.goto("/onboarding");
  await page.getByLabel("Your interests").fill("distributed systems and Java internals");
  await page.getByRole("button", { name: "Save interests" }).click();

  await expect(page).toHaveURL("/");
  expect(saved).toBe("distributed systems and Java internals");
});
