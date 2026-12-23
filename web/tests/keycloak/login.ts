import { readFileSync } from "node:fs";
import { join } from "node:path";
import type { Page } from "@playwright/test";

const realm = readFileSync(join(__dirname, "../../../keycloak/shop-realm.json"), "utf8");
const password = process.env.SHOP_LOCAL_USER_PASSWORD ?? /SHOP_LOCAL_USER_PASSWORD:([^}]*)\}/.exec(realm)?.[1] ?? "";

/** Signs a local test user in on Keycloak's own page. */
export async function login(page: Page, start: string, user: string) {
  await page.goto(start);
  await page.waitForURL(/localhost:8180/);
  await page.locator("#username").fill(user);
  const secret = page.locator("#password");
  if (!(await secret.isVisible())) await page.locator("#kc-login").click();
  await secret.fill(password);
  await page.locator("#kc-login").click();
}
