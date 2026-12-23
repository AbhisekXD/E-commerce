import { expect, test } from "@playwright/test";
import { login } from "./login";

test("a buyer signs in on the shop's host, returns to the page, refreshes tokens and signs out everywhere", async ({ page }) => {
  await login(page, "/account/orders", "customer-a@shop.test");
  await expect(page).toHaveURL("http://shop-a.localhost:3000/account/orders");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Orders");
  const refreshed = await page.request.post("/api/session", { headers: { Origin: "http://shop-a.localhost:3000" } });
  expect(refreshed.ok()).toBe(true);
  expect(await (await page.request.get("/api/session")).text()).toContain("customer-a@shop.test");
  const out = await page.request.post("/logout", { headers: { Origin: "http://shop-a.localhost:3000" } });
  expect(out.ok()).toBe(true);
  expect(await (await page.request.get("/api/session")).text()).not.toContain("customer-a");
  await page.goto("/account/orders");
  await expect(page.locator("#username")).toBeVisible();
});

test("a shop's owner opens the seller desk, and is refused by another shop", async ({ page }) => {
  await login(page, "/seller", "admin-a@shop.test");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Overview");
  await page.goto("http://shop-b.localhost:3000/seller");
  await expect(page).toHaveURL(/shop-b\.localhost:3000\/no-access/);
});

test("the platform admin opens the platform desk on the main host", async ({ page }) => {
  await login(page, "http://localhost:3000/platform", "platform@shop.test");
  await expect(page).toHaveURL("http://localhost:3000/platform");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Overview");
});
