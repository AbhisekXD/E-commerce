import { expect, test, type Browser, type Page } from "@playwright/test";
import sharp from "sharp";
import { login } from "../keycloak/login";

const run = Date.now().toString(36);
const shots = "test-results/shots-real";
/** Live news is normally there within a second; the outbox relay tries again after 15 s when a send fails. */
const live = { timeout: 75_000 };

async function person(browser: Browser, problems: string[]): Promise<Page> {
  const page = await (await browser.newContext({ baseURL: "http://shop-a.localhost:3000", viewport: { width: 1280, height: 900 } })).newPage();
  page.on("console", (m) => { if (m.type() === "error") problems.push(m.text()); });
  page.on("pageerror", (e) => problems.push(e.message));
  return page;
}

test("an order travels from search to delivery, live on both sides", async ({ browser }) => {
  const problems: string[] = [];
  const buyer = await person(browser, problems), seller = await person(browser, problems);
  await buyer.goto("/");
  await expect(buyer.getByRole("heading", { level: 1 })).toHaveText("Shop A");
  await expect.poll(() => buyer.evaluate(() => [...document.images].filter((i) => i.complete && i.naturalWidth > 0).length)).toBeGreaterThan(0);
  await buyer.screenshot({ path: `${shots}/home.png` });
  await buyer.getByRole("searchbox").fill("tote");
  await buyer.keyboard.press("Enter");
  await expect(buyer.getByRole("heading", { level: 1 })).toContainText("Results for");
  await buyer.getByRole("link", { name: /Canvas Market Tote/ }).click();
  await expect(buyer.getByRole("heading", { level: 1 })).toHaveText("Canvas Market Tote");
  await login(buyer, "/login?next=/p/canvas-market-tote", "customer-a@shop.test");
  await expect(buyer).toHaveURL(/shop-a\.localhost:3000\/p\/canvas-market-tote/);
  await buyer.getByRole("radio").last().check({ force: true });
  await expect(buyer).toHaveURL(/variant=\d+/);
  const save = buyer.getByRole("button", { name: "Save to wishlist" });
  if (await save.isVisible()) await save.click();
  await expect(buyer.getByRole("button", { name: "Remove from wishlist" })).toBeVisible();
  await buyer.getByRole("button", { name: "Add to cart" }).click();
  await expect(buyer.getByText("Added to cart")).toBeVisible();
  await buyer.screenshot({ path: `${shots}/product.png` });
  await buyer.goto("/wishlist");
  await expect(buyer.getByRole("link", { name: "Canvas Market Tote" })).toBeVisible();
  await buyer.getByRole("button", { name: "Remove Canvas Market Tote from wishlist" }).click();
  await buyer.goto("/cart");
  await expect(buyer.getByRole("link", { name: "Canvas Market Tote" }).first()).toBeVisible();
  await buyer.getByRole("button", { name: "One more" }).first().click();
  await expect(buyer.getByText("2 items")).toBeVisible();
  await buyer.getByRole("link", { name: "Check out" }).click();
  await buyer.getByLabel("Full name").fill("Asha Rao");
  await buyer.getByLabel("Mobile number").fill("9876543210");
  await buyer.getByLabel("House number and street").fill("12 MG Road");
  await buyer.getByLabel("PIN code").fill("411001");
  await buyer.getByLabel("City or town").fill("Pune");
  await buyer.getByLabel("State").selectOption("Maharashtra");
  await buyer.getByRole("radio", { name: /Cash on delivery/ }).check();
  await buyer.getByRole("button", { name: "Place order" }).click();
  await expect(buyer).toHaveURL(/\/account\/orders\/\d+/);
  await expect(buyer.getByText("Confirmed, pay on delivery")).toBeVisible();
  const id = /orders\/(\d+)/.exec(buyer.url())?.[1] ?? "";

  await login(seller, "/seller", "admin-a@shop.test");
  await expect(seller.getByRole("heading", { level: 1 })).toHaveText("Overview");
  await expect(seller.getByRole("heading", { name: "Revenue, last 14 days" })).toBeVisible();
  await seller.screenshot({ path: `${shots}/seller.png` });
  await seller.goto("/seller/orders");
  await seller.getByRole("link", { name: `Order ${id}`, exact: true }).click();
  await seller.getByRole("button", { name: "Mark as shipped" }).click();
  // The buyer's page is not reloaded: this arrives through Kafka, Redis and shop-realtime.
  await expect(buyer.locator("header").getByText("Shipped", { exact: true })).toBeVisible(live);
  await buyer.screenshot({ path: `${shots}/order.png` });
  await seller.getByRole("button", { name: "Delivered and paid" }).click();
  await expect(buyer.locator("header").getByText("Delivered", { exact: true })).toBeVisible(live);
  await buyer.goto("/account/notifications");
  await expect(buyer.getByRole("listitem").filter({ hasText: id }).first()).toBeVisible();
  await buyer.screenshot({ path: `${shots}/notifications.png` });
  await buyer.getByRole("button", { name: /Mark as read/ }).first().click();
  await buyer.getByRole("link", { name: new RegExp(`#${id} `) }).first().click();
  await expect(buyer).toHaveURL(new RegExp(`/account/orders/${id}`));
  await buyer.goto("/account/orders");
  await expect(buyer.getByRole("link", { name: `Order ${id}`, exact: true })).toBeVisible();
  expect(problems).toEqual([]);
});

test("a seller creates a product with a photo, renames it, and stock changes reach an open page", async ({ browser }) => {
  const problems: string[] = [];
  const seller = await person(browser, problems), visitor = await person(browser, problems);
  const name = `Web check ${run}`;
  await login(seller, "/seller/products/new", "admin-a@shop.test");
  await seller.getByLabel("Name", { exact: true }).fill(name);
  await seller.getByLabel("Category").selectOption({ index: 1 });
  await seller.getByRole("textbox", { name: "Price" }).fill("250");
  await seller.getByRole("textbox", { name: "Stock" }).fill("30");
  await seller.getByRole("button", { name: "Create product" }).click();
  await expect(seller.getByRole("heading", { name: "Photos" })).toBeVisible();
  const editor = seller.url();
  const buffer = await sharp({ create: { width: 800, height: 1000, channels: 3, background: "#0b5c63" } }).png().toBuffer();
  await seller.getByLabel("Add photo for All variants").setInputFiles({ name: "check.png", mimeType: "image/png", buffer });
  await expect(seller.getByRole("img", { name: `${name}, All variants, photo 1` })).toBeVisible();
  const slug = `web-check-${run}`;
  await visitor.goto(`/p/${slug}`);
  await expect(visitor.getByRole("heading", { level: 1 })).toHaveText(name);
  await expect(visitor.getByText("In stock")).toBeVisible();

  for (let page = 0; page < 10; page++) {
    await seller.goto(`/seller/inventory?page=${page || ""}`);
    if (await seller.getByRole("button", { name: `Adjust stock of ${name}` }).count()) break;
  }
  await seller.getByRole("button", { name: `Adjust stock of ${name}` }).click();
  await seller.getByRole("radio", { name: "Remove units" }).check();
  await seller.getByLabel("Units", { exact: true }).fill("30");
  await seller.getByRole("button", { name: "Update stock" }).click();
  await expect(visitor.getByRole("button", { name: "Sold out" })).toBeVisible(live);

  await seller.goto(editor);
  await seller.getByLabel("Name", { exact: true }).fill(`${name} renamed`);
  await seller.getByRole("button", { name: "Save changes" }).click();
  await expect(seller.getByText("Changes saved")).toBeVisible();
  await visitor.reload();
  await expect(visitor.getByRole("heading", { level: 1 })).toHaveText(`${name} renamed`);
  await seller.getByRole("button", { name: "Delete product" }).click();
  await seller.getByRole("dialog").getByRole("button", { name: "Delete product" }).click();
  await expect(seller).toHaveURL(/\/seller\/products$/);
  await expect(seller.getByText(`${name} renamed`, { exact: true })).toHaveCount(0);
  expect((await visitor.goto(`/p/${slug}`))?.status()).toBe(404);
  problems.splice(0, problems.length, ...problems.filter((p) => !p.includes("404"))); // that page is meant to be gone
  expect(problems).toEqual([]);
});

test("the platform admin opens a new shop and closes it again", async ({ browser }) => {
  const problems: string[] = [];
  const admin = await person(browser, problems);
  const name = `Web check ${run}`;
  await login(admin, "http://localhost:3000/platform", "platform@shop.test");
  await expect(admin.getByRole("heading", { level: 1 })).toHaveText("Overview");
  await admin.goto("http://localhost:3000/platform/shops");
  await admin.getByRole("button", { name: "Create shop" }).click();
  const form = admin.getByRole("dialog");
  await form.getByLabel("Name").fill(name);
  await form.getByRole("button", { name: "Create shop" }).click();
  await expect(admin.getByText("Shop created")).toBeVisible();
  const visitor = await person(browser, problems);
  await visitor.goto(`http://web-check-${run}.localhost:3000/`);
  await expect(visitor.getByRole("heading", { level: 1 })).toHaveText(name);
  await admin.getByRole("button", { name: `Close ${name}` }).click();
  await admin.getByRole("dialog").getByRole("button", { name: "Close shop" }).click();
  await expect(admin.getByRole("button", { name: `Open ${name}` })).toBeVisible();
  await admin.screenshot({ path: `${shots}/platform.png` });
  expect(problems).toEqual([]);
});
