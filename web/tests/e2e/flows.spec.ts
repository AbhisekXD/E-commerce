import { createHmac } from "node:crypto";
import { expect, test } from "@playwright/test";
import { testEnv } from "./env";
import { SHOP_A, signInAs } from "./session";

test("a buyer picks a variant, chooses cash, and cannot cancel a confirmed order", async ({ page, context }) => {
  await signInAs(context, "buyer", "flow");
  await page.goto("/p/classic-t-shirt");
  await page.getByRole("radio", { name: "Indigo" }).check({ force: true });
  await expect(page).toHaveURL(/variant=\d+/);
  await page.getByRole("button", { name: "Add to cart" }).click();
  await expect(page.getByTestId("cart-count")).toHaveText("1");
  await page.goto("/cart");
  await page.getByRole("button", { name: "One more" }).click();
  await expect(page.getByText("2 items")).toBeVisible();
  await page.getByRole("link", { name: "Check out" }).click();
  await page.getByLabel("Full name").fill("Asha Rao");
  await page.getByLabel("Mobile number").fill("9876543210");
  await page.getByLabel("House number and street").fill("12 MG Road");
  await page.getByLabel("PIN code").fill("411001");
  await page.getByLabel("City or town").fill("Pune");
  await page.getByLabel("State").selectOption("Maharashtra");
  await page.getByRole("button", { name: "Place order" }).dblclick();
  await expect(page.getByText(/Order placed/)).toBeVisible();
  await expect(page.getByText("Confirmed, pay on delivery")).toBeVisible();
  await expect(page.getByRole("button", { name: "Cancel order" })).toHaveCount(0);
  await page.goto("/account/orders");
  await expect(page.getByRole("link", { name: /^Order \d+$/ })).toHaveCount(1);
});

test("a declined online payment leaves an order that can be paid again or cancelled", async ({ page, context }) => {
  await signInAs(context, "buyer", "declined");
  await page.goto("/p/canvas-market-tote");
  await page.getByRole("button", { name: "Add to cart" }).click();
  await expect(page.getByTestId("cart-count")).toHaveText("1");
  await page.goto("/checkout");
  await page.getByLabel("Full name").fill("Asha Rao");
  await page.getByLabel("Mobile number").fill("9876543210");
  await page.getByLabel("House number and street").fill("12 MG Road");
  await page.getByLabel("PIN code").fill("411001");
  await page.getByLabel("City or town").fill("Pune");
  await page.getByLabel("State").selectOption("Maharashtra");
  await page.getByRole("radio", { name: /Pay online/ }).check();
  await page.getByRole("button", { name: "Place order" }).click();
  await expect(page.getByText(/not paid yet/)).toBeVisible();
  await expect(page.getByRole("radio", { name: /Cash on delivery/ })).toBeVisible();
  await page.getByRole("button", { name: "Cancel order" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Cancel order" }).click();
  await expect(page.locator("header").getByText("Cancelled", { exact: true })).toBeVisible();
});

test("the seller's change reaches an open product page live", async ({ browser }) => {
  const buyerContext = await browser.newContext(), ownerContext = await browser.newContext();
  await signInAs(buyerContext, "buyer", "live-buyer");
  await signInAs(ownerContext, "owner", "live-owner");
  const product = await buyerContext.newPage(), desk = await ownerContext.newPage();
  await product.goto("/p/block-print-stole");
  await expect(product.getByText("In stock")).toBeVisible();
  await desk.goto("/seller/inventory");
  await desk.getByRole("button", { name: "Adjust stock of Block print stole, Haldi" }).click();
  await desk.getByRole("radio", { name: "Remove units" }).check();
  await desk.getByLabel("Units", { exact: true }).fill("38");
  await desk.getByRole("button", { name: "Update stock" }).click();
  await expect(product.getByText("Only a few left").first()).toBeVisible({ timeout: 5_000 });
  await buyerContext.close(); await ownerContext.close();
});

test("the owner creates a product, adds a photo and sees it in the shop", async ({ page, context }) => {
  await signInAs(context, "owner", "creator");
  await page.goto("/seller/products/new");
  await page.getByLabel("Name", { exact: true }).fill("Khadi shirt");
  await page.getByLabel("Category").selectOption("T-shirts");
  await page.getByRole("textbox", { name: "Price" }).fill("1450");
  await page.getByRole("textbox", { name: "Stock" }).fill("12");
  await page.getByRole("button", { name: "Create product" }).click();
  await expect(page.getByRole("heading", { name: "Photos" })).toBeVisible();
  const photo = await page.request.get("http://localhost:4010/media/tshirt-3f7a4d-0.webp");
  await page.getByLabel("Add photo for All variants").setInputFiles({ name: "shirt.webp", mimeType: "image/webp", buffer: await photo.body() });
  await expect(page.getByRole("img", { name: "Khadi shirt, All variants, photo 1" })).toBeVisible();
  await page.getByRole("button", { name: "Remove All variants, photo 1" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Remove photo" }).click();
  await expect(page.getByRole("img", { name: "Khadi shirt, All variants, photo 1" })).toHaveCount(0);
  await page.goto("/p/khadi-shirt");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Khadi shirt");
  await page.goBack();
  await page.getByLabel("Name", { exact: true }).fill("Khadi overshirt");
  await page.getByRole("button", { name: "Save changes" }).click();
  await expect(page.getByText("Changes saved")).toBeVisible();
  await page.goto("/p/khadi-shirt");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Khadi overshirt"); // not the cached name
});

test("the owner adds a colour and later deletes the product", async ({ page, context }) => {
  await signInAs(context, "owner", "extender");
  await page.goto("/seller/products?q=festive");
  await page.getByRole("link", { name: "Festive table runner" }).click();
  await page.getByRole("button", { name: /Add size, colour/ }).click();
  await page.getByLabel(/^New /).fill("Neem");
  await page.getByRole("textbox", { name: "Stock" }).fill("4");
  await page.getByRole("button", { name: "Add to product" }).click();
  await expect(page.getByRole("heading", { name: "Neem" }).first()).toBeVisible();
  await page.goto("/p/festive-table-runner");
  await expect(page.getByRole("radio", { name: /Neem/ })).toBeVisible();
  await page.goBack();
  await page.getByRole("button", { name: "Delete product" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Delete product" }).click();
  await expect(page).toHaveURL(/\/seller\/products$/);
  expect((await page.goto("/p/festive-table-runner"))?.status()).toBe(404);
});

test("roles open only their own pages", async ({ page, context }) => {
  await page.goto("/account/orders").catch(() => undefined); // the sign-in server does not exist in this run
  const res = await page.request.get("/seller", { maxRedirects: 0 });
  expect(res.status()).toBe(307);
  expect(new URL(res.headers().location ?? "", "http://shop-a.localhost:3000").href).toBe("http://shop-a.localhost:3000/login?next=%2Fseller");
  await signInAs(context, "staff");
  await page.goto("/seller");
  await expect(page).toHaveURL(/\/seller\/orders/);
  await expect(page.getByRole("link", { name: "Products" })).toHaveCount(0);
  await page.goto("/seller/products");
  await expect(page).toHaveURL(/no-access/);
  await page.goto("/platform");
  await expect(page).toHaveURL(/no-access/);
});

test("shops stay apart", async ({ page, request }) => {
  await page.goto("http://shop-b.localhost:3000/");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Neem House");
  expect((await request.get("http://shop-b.localhost:3000/p/classic-t-shirt")).status()).toBe(404);
  expect((await request.get(`http://shop-b.localhost:3000/${SHOP_A}/p/classic-t-shirt`)).status()).toBe(404);
  expect((await request.get("http://nobody.localhost:3000/")).status()).toBe(404);
  const spoofed = await request.get("http://shop-b.localhost:3000/api/proxy/products", { headers: { "X-Tenant-Id": SHOP_A } });
  expect(((await spoofed.json()) as { data: { totalItems: number } }).data.totalItems).toBe(0);
});

test("the server refuses what a page must not do", async ({ request }) => {
  const at = "http://shop-a.localhost:3000";
  expect((await request.get(`${at}/api/proxy/internal/shops?host=shop-b.localhost`)).status()).toBe(404);
  expect((await request.post(`${at}/api/proxy/cart/items`, { data: {}, headers: { Origin: "http://shop-b.localhost:3000" } })).status()).toBe(403);
  expect((await request.post(`${at}/logout`, { headers: { Origin: "http://shop-b.localhost:3000" } })).status()).toBe(403);
  expect((await request.post(`${at}/api/live/ticket`, { headers: { Origin: at } })).status()).toBe(401);
  const body = JSON.stringify({ tenantId: SHOP_A, slug: "classic-t-shirt" });
  const signature = createHmac("sha256", testEnv.REVALIDATE_SECRET).update(body).digest("hex");
  const send = (sig: string) => request.post(`${at}/api/revalidate`, { data: Buffer.from(body), headers: { "x-signature": sig, "Content-Type": "application/json" } });
  expect((await send(signature)).status()).toBe(200);
  expect((await send("0".repeat(64))).status()).toBe(401);
});

test("repeat product views do not reach the API until it announces a change; private pages are never stored", async ({ request, page, context }) => {
  const at = "http://shop-a.localhost:3000", path = "/p/striped-table-runner";
  const calls = async () => ((await (await request.get("http://localhost:4010/hits")).json()) as Record<string, number>)["/api/products/striped-table-runner"];
  await request.get(at + path);
  const before = await calls();
  await request.get(at + path);
  const res = await request.get(at + path);
  expect(await calls()).toBe(before);
  const body = JSON.stringify({ tenantId: SHOP_A, slug: "striped-table-runner" });
  await request.post(`${at}/api/revalidate`, { data: Buffer.from(body), headers: { "Content-Type": "application/json", "x-signature": createHmac("sha256", testEnv.REVALIDATE_SECRET).update(body).digest("hex") } });
  await request.get(at + path);
  expect(await calls()).toBe((before ?? 0) + 1);
  expect(res.headers()["content-security-policy"]).toContain("frame-ancestors 'none'");
  await signInAs(context, "buyer", "headers");
  const own = await page.request.get("/account/orders");
  expect(own.headers()["cache-control"]).toContain("no-store");
  const session = await (await page.request.get("/api/session")).text();
  expect(session).toContain("headers@shop.test");
  expect(session).not.toMatch(/token/i);
});

test("everything needed to buy works with the keyboard", async ({ page, context }) => {
  await signInAs(context, "buyer", "keys");
  await page.goto("/p/block-print-stole");
  await page.keyboard.press("Tab");
  await expect(page.getByRole("link", { name: "Skip to content" })).toBeFocused();
  await page.keyboard.press("Enter");
  await expect(page.locator("#main")).toBeFocused();
  await page.getByRole("radio", { name: "Haldi" }).focus();
  await page.keyboard.press("ArrowRight");
  await expect(page.getByRole("radio", { name: "Leaf" })).toBeChecked();
  await page.keyboard.press("Tab");
  await expect(page.getByRole("button", { name: "Add to cart" })).toBeFocused();
  await page.keyboard.press("Enter");
  await expect(page.getByText("Added to cart")).toBeVisible();
  await page.setViewportSize({ width: 360, height: 780 });
  const menu = page.getByRole("button", { name: "Menu" });
  await menu.focus();
  await page.keyboard.press("Enter");
  await expect(page.getByRole("dialog", { name: "Menu" })).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(menu).toBeFocused();
});
