import { expect, test, type Page } from "@playwright/test";

const me = {
  id: "00000000-0000-0000-0000-000000000001",
  email: "dev@lodestar.local",
  name: "Dev User",
  interestProfile: "distributed systems and Java internals",
  onboarded: true,
  profileVersion: 2,
  likedThemes: ["distributed systems"],
  dislikedThemes: ["crypto"],
};

const settings = {
  enabled: true,
  learnFromFeedback: true,
  learnFromReading: true,
  learnFromChat: true,
  learnFromReview: true,
  weeklyReflection: true,
};

const existingMemory = {
  id: 1,
  category: "preference",
  content: "Prefers concise explanations",
  source: "manual",
  createdAt: "2026-12-24T10:00:00Z",
  updatedAt: "2026-12-24T10:00:00Z",
  lastReinforcedAt: null,
};

async function mockCommon(
  page: Page,
  options: { meValue?: typeof me; memory?: typeof memoryView; onLogout?: () => void; onDeleteAccount?: () => void } = {},
) {
  const meValue = options.meValue ?? me;
  await page.route("**/api/learning/overview", (route) =>
    route.fulfill({ json: { dueCount: 0, nextDueAt: null, weakSpotCount: 0 } }),
  );
  await page.route("**/api/me", (route) => {
    if (route.request().method() === "DELETE") {
      options.onDeleteAccount?.();
      return route.fulfill({ status: 204 });
    }
    return route.fulfill({ json: meValue });
  });
  await page.route("**/api/logout", (route) => {
    options.onLogout?.();
    return route.fulfill({ status: 204 });
  });
  await page.route("**/api/memory**", (route) => route.fulfill({ json: options.memory ?? memoryView }));
}

const memoryView = {
  settings,
  items: [existingMemory],
  lastConsolidatedAt: null,
};

test("saves user memory settings", async ({ page }) => {
  let saved: Record<string, boolean> | null = null;
  await mockCommon(page);
  await page.route("**/api/memory/settings", async (route) => {
    saved = JSON.parse(route.request().postData() ?? "{}");
    await route.fulfill({ json: saved });
  });

  await page.goto("/settings");
  await expect(page.getByRole("heading", { name: "Memory" })).toBeVisible();
  await page.getByLabel("Learn from discussions").uncheck();
  await page.getByRole("button", { name: "Save memory settings" }).click();

  await expect(page.getByText("Memory settings saved.")).toBeVisible();
  expect(saved).not.toBeNull();
  expect(saved!.learnFromChat).toBe(false);
  expect(saved!.enabled).toBe(true);
});

test("adds, edits, deletes, and clears memories", async ({ page }) => {
  let items = [existingMemory];
  let nextId = 2;
  let cleared = false;
  await mockCommon(page);
  await page.route("**/api/memory**", async (route) => {
    const method = route.request().method();
    const path = new URL(route.request().url()).pathname;
    if (method === "GET" && path === "/api/memory") {
      return route.fulfill({
        json: { settings, items, lastConsolidatedAt: null },
      });
    }
    if (method === "POST" && path === "/api/memory/items") {
      const body = JSON.parse(route.request().postData() ?? "{}");
      const item = {
        id: nextId++,
        category: body.category,
        content: body.content,
        source: "manual",
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
        lastReinforcedAt: null,
      };
      items = [...items, item];
      return route.fulfill({ status: 201, json: item });
    }
    if (method === "PATCH" && path.startsWith("/api/memory/items/")) {
      const id = Number(path.split("/").pop());
      const body = JSON.parse(route.request().postData() ?? "{}");
      items = items.map((item) => item.id === id ? { ...item, ...body } : item);
      return route.fulfill({ json: items.find((item) => item.id === id) });
    }
    if (method === "DELETE" && path === "/api/memory/items") {
      cleared = true;
      items = [];
      return route.fulfill({ status: 204 });
    }
    if (method === "DELETE" && path.startsWith("/api/memory/items/")) {
      const id = Number(path.split("/").pop());
      items = items.filter((item) => item.id !== id);
      return route.fulfill({ status: 204 });
    }
    return route.fulfill({ json: { settings, items, lastConsolidatedAt: null } });
  });

  await page.goto("/settings");
  await expect(page.getByText("Prefers concise explanations")).toBeVisible();

  await page.getByLabel("Memory category").selectOption("goal");
  await page.getByLabel("New memory").fill("Finish distributed systems book");
  await page.getByRole("button", { name: "Add memory" }).click();
  await expect(page.getByText("Finish distributed systems book")).toBeVisible();

  await page.getByRole("button", { name: "Edit memory: Prefers concise explanations" }).click();
  await page.getByLabel("Edit memory", { exact: true }).fill("Prefers clear examples");
  await page.getByRole("button", { name: "Save memory", exact: true }).click();
  await expect(page.getByText("Prefers clear examples")).toBeVisible();

  await page.getByRole("button", { name: "Delete memory: Finish distributed systems book" }).click();
  await expect(page.getByText("Finish distributed systems book")).toHaveCount(0);

  await page.getByRole("button", { name: "Clear all memory" }).click();
  await page.getByRole("button", { name: "Confirm clear" }).click();
  await expect(page.getByText("No memories yet.")).toBeVisible();
  expect(cleared).toBe(true);
});

test("resets learned interests after confirmation", async ({ page }) => {
  let reset = false;
  await mockCommon(page);
  await page.route("**/api/profile/themes", (route) => {
    reset = route.request().method() === "DELETE";
    return route.fulfill({ status: 204 });
  });

  await page.goto("/settings");
  await expect(page.getByText("distributed systems", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Reset learned interests" }).click();
  await page.getByRole("button", { name: "Confirm reset" }).click();

  await expect(page.getByText("Learned interests cleared. Your stream will refill as rescoring completes.")).toBeVisible();
  expect(reset).toBe(true);
});

test("signs out from account settings", async ({ page }) => {
  let loggedOut = false;
  await mockCommon(page, { onLogout: () => { loggedOut = true; } });

  await page.goto("/settings");
  await expect(page.getByText("Signed in as")).toBeVisible();
  await page.getByRole("button", { name: "Sign out" }).click();

  await expect(page).toHaveURL("/login");
  expect(loggedOut).toBe(true);
});

test("deletes account after confirmation", async ({ page }) => {
  let deleted = false;
  await mockCommon(page, { onDeleteAccount: () => { deleted = true; } });

  await page.goto("/settings");
  await page.getByRole("button", { name: "Delete account" }).click();
  await expect(page.getByText(/permanently deletes your account/i)).toBeVisible();
  await page.getByRole("button", { name: "Confirm delete" }).click();

  await expect(page).toHaveURL("/login");
  expect(deleted).toBe(true);
});
