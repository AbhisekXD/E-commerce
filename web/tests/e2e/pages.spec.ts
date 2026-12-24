import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";
import { signInAs, type Person } from "./session";

const widths = [360, 768, 1280, 1920];
const pages: { name: string; path: string; as?: Person; ready: string; before?: (p: Page) => Promise<void> }[] = [
  { name: "home", path: "/", ready: "Dhaaga & Co" },
  { name: "category", path: "/c/2", ready: "Kurtas" },
  { name: "search", path: "/search?q=tote", ready: "Results for" },
  { name: "search-empty", path: "/search?q=zzzz", ready: "Results for" },
  { name: "product", path: "/p/handloom-cotton-kurta", ready: "Handloom cotton kurta" },
  { name: "product-sold-out", path: "/p/floor-cushion-cover", ready: "Floor cushion cover" },
  { name: "cart-visitor", path: "/cart", ready: "Cart" },
  { name: "not-found", path: "/p/nothing-here", ready: "Page not found" },
  { name: "join", path: "/join?next=/cart", as: "newcomer", ready: "Join Dhaaga & Co" },
  { name: "cart", path: "/cart", as: "buyer", ready: "Cart", before: fillCart },
  { name: "checkout", path: "/checkout", as: "buyer", ready: "Check out", before: fillCart },
  { name: "wishlist", path: "/wishlist", as: "buyer", ready: "Wishlist", before: fillCart },
  { name: "orders", path: "/account/orders", as: "buyer", ready: "Orders", before: placeOrder },
  { name: "order", path: "/account/orders/latest", as: "buyer", ready: "Order", before: placeOrder },
  { name: "order-cash", path: "/account/orders/latest", as: "buyer", ready: "Order", before: placeCashOrder },
  { name: "notifications", path: "/account/notifications", as: "buyer", ready: "Notifications", before: placeOrder },
  { name: "seller", path: "/seller", as: "owner", ready: "Overview" },
  { name: "seller-orders", path: "/seller/orders", as: "owner", ready: "Orders", before: placeOrder },
  { name: "seller-order", path: "/seller/orders/latest", as: "owner", ready: "Order", before: placeCashOrder },
  { name: "seller-stock", path: "/seller/inventory", as: "owner", ready: "Stock" },
  { name: "seller-products", path: "/seller/products", as: "owner", ready: "Products" },
  { name: "seller-new", path: "/seller/products/new", as: "owner", ready: "New product" },
  { name: "seller-product", path: "/seller/products/101", as: "owner", ready: "Handloom cotton kurta" },
  { name: "seller-categories", path: "/seller/categories", as: "owner", ready: "Categories" },
  { name: "platform", path: "/platform", as: "platform", ready: "Overview" },
  { name: "platform-shops", path: "/platform/shops", as: "platform", ready: "Shops" },
  { name: "no-access", path: "/seller", as: "buyer", ready: "This account has no access here" },
];

const call = (page: Page, method: string, path: string, data?: object) =>
  page.request.fetch(`/api/proxy/${path}`, { method, headers: { Origin: "http://shop-a.localhost:3000", "Idempotency-Key": crypto.randomUUID() }, ...(data && { data }) });
async function fillCart(page: Page) {
  for (const id of [5001, 5013]) expect((await call(page, "POST", "cart/items", { variantId: id, quantity: 1 })).ok()).toBe(true);
  await call(page, "PUT", "wishlist/5020");
}
let latest = 0;
async function placeOrder(page: Page) {
  await fillCart(page);
  const res = await call(page, "POST", "orders/checkout", { shippingAddress: { fullName: "Asha Rao", phone: "9876543210", line1: "Flat 4, Sai Krupa, 12 MG Road", line2: "Near the post office", city: "Pune", state: "Maharashtra", pincode: "411001" } });
  latest = ((await res.json()) as { data: { id: number } }).data.id;
}
async function placeCashOrder(page: Page) {
  await placeOrder(page);
  expect((await call(page, "POST", `payments/${latest}/start`, { method: "COD" })).ok()).toBe(true);
}

for (const p of pages) {
  test(`${p.name} works at every width`, async ({ page, context }) => {
    const problems: string[] = [];
    page.on("console", (m) => { if (m.type() === "error" || m.type() === "warning") problems.push(m.text()); });
    page.on("pageerror", (e) => problems.push(e.message));
    if (p.as) await signInAs(context, p.as, `${p.name}-user`);
    if (p.before) await p.before(page);
    if (p.path.includes("latest") && p.name === "order") { await call(page, "POST", `orders/${latest}/cancel`); await placeOrder(page); }
    for (const width of widths) {
      await page.setViewportSize({ width, height: width < 700 ? 780 : 900 });
      await page.goto(p.path.replace("latest", String(latest)));
      await expect(page.getByRole("heading", { level: 1 })).toContainText(p.ready);
      await expect(page.locator(".skeleton")).toHaveCount(0);
      // Lazy pictures load when they are scrolled into view; those hidden at this width never do.
      await page.evaluate(async () => { for (let y = 0; y < document.body.scrollHeight; y += 500) { window.scrollTo(0, y); await new Promise((r) => setTimeout(r, 40)); } window.scrollTo(0, 0); });
      await expect.poll(() => page.evaluate(() => [...document.images].filter((i) => i.getClientRects().length > 0).every((i) => i.complete && i.naturalWidth > 0)), { timeout: 20_000 }).toBe(true);
      await page.screenshot({ path: `test-results/shots/${p.name}-${width}.png`, fullPage: true });
      expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth), `overflow at ${width}`).toBe(0);
      if (width === 360 || width === 1280) {
        const { violations } = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa", "best-practice"]).analyze();
        expect(violations.map((v) => `${v.id} at ${width}: ${v.nodes.slice(0, 3).map((n) => n.html.slice(0, 160)).join(" | ")}`)).toEqual([]);
      }
    }
    // The browser itself reports the 404 document of the not-found page.
    expect(problems.filter((t) => !(p.name === "not-found" && t.includes("404")))).toEqual([]);
  });
}
