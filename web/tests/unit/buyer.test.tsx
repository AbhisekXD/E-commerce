import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { JoinShop } from "@/features/auth";
import { CartView } from "@/features/cart";
import { totals, withQuantity } from "@/features/cart/useCart";
import { ProductGrid, ProductView, SortMenu } from "@/features/catalog";
import { CheckoutForm } from "@/features/checkout";
import { addressSchema } from "@/features/checkout/schema";
import { NotificationList, useNotificationStream } from "@/features/notifications";
import { OrderHistory, OrderView } from "@/features/orders";
import { payWithRazorpay } from "@/features/payments/razorpay";
import { WishlistView } from "@/features/wishlist";
import type { Cart, Order } from "@/shared/api/types";
import { HttpResponse } from "msw";
import { cart, emptyCart, line, order, tshirt } from "./fixtures";
import { show } from "./render";
import { buyer, http, ok, problem, server, signedIn, url } from "./server";
import { FakeStream, push, replace } from "./setup";

const api = (path: string) => url(`/api/proxy${path}`);
const stock = http.get(api("/products/501/stock"), () => ok({}));
const noList = http.get(api("/wishlist"), () => ok([]));
const ticket = http.post(url("/api/live/ticket"), () => new Response(null, { status: 204 }) as never);
const methods = (...m: string[]) => http.get(api("/payments/methods"), () => ok(m));
const view = <ProductView page={tshirt} crumbs={null} shopId="s1">About</ProductView>;

describe("product page", () => {
  it("adds the chosen variant", async () => {
    let sent: unknown;
    server.use(signedIn(), stock, noList, http.post(api("/cart/items"), async ({ request }) => { sent = await request.json(); return ok(cart); }));
    show(view);
    await userEvent.click(screen.getByRole("radio", { name: "Blue" }));
    expect(screen.getByText("₹549")).toBeVisible();
    expect(location.search).toBe("?variant=5003");
    await userEvent.click(screen.getByRole("button", { name: "Add to cart" }));
    expect(await screen.findByText("Added to cart")).toBeVisible();
    expect(sent).toEqual({ variantId: 5003, quantity: 1 });
  });
  it("opens the variant of a shared link", async () => {
    window.history.replaceState(null, "", "/p/x?variant=5002");
    server.use(signedIn(null), stock);
    show(view);
    expect(await screen.findByRole("radio", { name: "M" })).toBeChecked();
    window.history.replaceState(null, "", "/");
  });
  it("shows a live sell-out and ignores older news", async () => {
    server.use(signedIn(null), stock);
    show(view);
    await waitFor(() => expect(FakeStream.all).toHaveLength(1));
    const s = FakeStream.all[0];
    expect(s?.url).toBe("/live/products/501?tenant=s1");
    s?.send({ type: "stock", id: 5001, data: { status: "OUT_OF_STOCK" }, version: 9 });
    expect(await screen.findByRole("button", { name: "Sold out" })).toBeDisabled();
    s?.send({ type: "stock", id: 5001, data: { status: "IN_STOCK" }, version: 8 });
    expect(screen.getByRole("button", { name: "Sold out" })).toBeDisabled();
  });
  it("says when the item just sold out", async () => {
    server.use(signedIn(), stock, noList, http.post(api("/cart/items"), () => problem(422, "INSUFFICIENT_STOCK")));
    show(view);
    await userEvent.click(screen.getByRole("button", { name: "Add to cart" }));
    expect(await screen.findByText("Sorry, that just sold out.")).toBeVisible();
  });
  it("saves to and removes from the wishlist", async () => {
    server.use(signedIn(), stock, noList, http.put(api("/wishlist/5001"), () => ok([{ variantId: 5001 }])), http.delete(api("/wishlist/5001"), () => new Response(null, { status: 204 }) as never));
    show(view);
    await userEvent.click(screen.getByRole("button", { name: "Save to wishlist" }));
    await userEvent.click(await screen.findByRole("button", { name: "Remove from wishlist" }));
    expect(await screen.findByRole("button", { name: "Save to wishlist" })).toBeVisible();
  });
});

describe("listing", () => {
  it("shows price, discount and stock state", () => {
    show(<ProductGrid products={[{ id: 1, slug: "a", name: "Kurta", categoryId: 1, minPrice: 500, maxPrice: 600, mrp: 1000, imageUrl: null, stock: "OUT_OF_STOCK" }, { id: 2, slug: "b", name: "Stole", categoryId: 1, minPrice: 5, maxPrice: 5, mrp: null, imageUrl: null, stock: "LOW_STOCK" }]} />);
    expect(screen.getByRole("link", { name: "Kurta" })).toHaveAttribute("href", "/p/a");
    const [kurta, stole] = screen.getAllByRole("listitem");
    expect(kurta).toHaveTextContent(/Sold out.*From ₹500.*50% off/);
    expect(stole).toHaveTextContent(/Only a few left.*Stole.*₹5/);
    expect(stole).not.toHaveTextContent("From");
  });
  it("sorts through the URL", async () => {
    show(<SortMenu value="newest" />);
    await userEvent.selectOptions(screen.getByLabelText("Sort by"), "price_asc");
    expect(push).toHaveBeenCalledWith("/?sort=price_asc", { scroll: false });
  });
});

describe("cart", () => {
  it("sums paise exactly", () => {
    expect(totals([{ ...line, unitPrice: 0.1, quantity: 3 }]).subtotal).toBe(0.3);
    expect(withQuantity(cart, 5001, 3)).toMatchObject({ subtotal: 1497.3, itemCount: 3 });
    expect(withQuantity(cart, 5001, 0).lines).toEqual([]);
  });
  it("asks a visitor to sign in", async () => {
    server.use(signedIn(null));
    show(<CartView />);
    expect(await screen.findByRole("link", { name: "Sign in" })).toHaveAttribute("href", "/login?next=/cart");
  });
  it("asks a new account to join, and a non-buyer to switch", async () => {
    server.use(signedIn({ ...buyer, tenant: null }));
    const { unmount } = show(<CartView />);
    expect(await screen.findByText(/Join this shop/)).toBeVisible();
    unmount();
    server.use(signedIn({ ...buyer, roles: ["SHOP_ADMIN"] }));
    show(<CartView />);
    expect(await screen.findByText("This account cannot buy")).toBeVisible();
  });
  it("sends one request for many taps, and reapplies after a conflict", async () => {
    const bodies: unknown[] = [];
    let server_: Cart = cart;
    server.use(signedIn(), http.get(api("/cart"), () => ok(server_)), http.patch(api("/cart/items/5001"), async ({ request }) => {
      const b = (await request.json()) as { quantity: number; version: number };
      bodies.push(b);
      if (b.version === 3) { server_ = { ...cart, version: 4 }; return problem(409, "CONCURRENT_MODIFICATION"); }
      server_ = { ...withQuantity(cart, 5001, b.quantity), version: 5 };
      return ok(server_);
    }));
    show(<CartView />);
    const more = await screen.findByRole("button", { name: "One more" });
    await userEvent.click(more); await userEvent.click(more); await userEvent.click(more);
    expect(screen.getAllByText("₹1,996.40")[0]).toBeVisible();
    await waitFor(() => expect(bodies).toEqual([{ quantity: 4, version: 3 }, { quantity: 4, version: 4 }]));
    expect(await screen.findByText("4 items")).toBeVisible();
  });
  it("removes a line, and blocks checkout for what is gone", async () => {
    let now: Cart = { ...cart, lines: [{ ...line, stock: "OUT_OF_STOCK" }] };
    server.use(signedIn(), http.get(api("/cart"), () => ok(now)), http.delete(api("/cart/items/5001"), () => { now = emptyCart; return ok(now); }));
    show(<CartView />);
    expect(await screen.findByRole("button", { name: "Check out" })).toBeDisabled();
    await userEvent.click(screen.getByRole("button", { name: /Remove Classic/ }));
    expect(await screen.findByText("Your cart is empty")).toBeVisible();
  });
  it("offers to load again after a failure", async () => {
    server.use(signedIn(), http.get(api("/cart"), () => problem(404, "RESOURCE_NOT_FOUND")));
    show(<CartView />);
    expect(await screen.findByRole("alert")).toHaveTextContent("Load the cart again");
  });
});

it("wishlist moves items to the cart and removes them", async () => {
  const item = { variantId: 5001, productId: 501, productSlug: "a", productName: "Classic T-shirt", label: "L", imageUrl: null, price: 499, mrp: null, stock: "IN_STOCK", sellable: true, addedAt: "" };
  server.use(signedIn(), http.get(api("/wishlist"), () => ok([item, { ...item, variantId: 5002, productName: "Stole", sellable: false }])),
    http.post(api("/wishlist/5001/move-to-cart"), () => ok(cart)), http.delete(api("/wishlist/5002"), () => new Response(null, { status: 204 }) as never));
  show(<WishlistView />);
  expect(await screen.findByText("No longer sold")).toBeVisible();
  expect(screen.getAllByRole("button", { name: "Move to cart" })[1]).toBeDisabled();
  expect(screen.queryByRole("link", { name: "Stole" })).toBeNull();
  await userEvent.click((await screen.findAllByRole("button", { name: "Move to cart" }))[0] as HTMLElement);
  expect(await screen.findByText("Moved to cart")).toBeVisible();
  await userEvent.click(screen.getByRole("button", { name: "Remove Stole from wishlist" }));
  expect(await screen.findByText("Nothing saved yet")).toBeVisible();
});

describe("checkout", () => {
  const fill = async () => {
    await userEvent.type(await screen.findByLabelText("Mobile number"), "+91 98765 43210");
    await userEvent.type(screen.getByLabelText("House number and street"), "12 MG Road");
    await userEvent.type(screen.getByLabelText("PIN code"), "411001");
    await userEvent.type(screen.getByLabelText("City or town"), "Pune");
    await userEvent.selectOptions(screen.getByLabelText("State"), "Maharashtra");
  };
  const form = <CheckoutForm shopName="Shop A" defaultName="Asha Rao" />;
  it("cleans and checks the address", () => {
    const good = { fullName: "Asha Rao", phone: "098765 43210", line1: "12 MG Road", line2: " ", city: "Pune", state: "Maharashtra", pincode: "411001" };
    expect(addressSchema.parse(good)).toMatchObject({ phone: "9876543210", line2: null });
    expect(addressSchema.safeParse({ ...good, pincode: "011001" }).success).toBe(false);
    expect(addressSchema.safeParse({ ...good, phone: "12345" }).success).toBe(false);
  });
  it("offers only what the shop can take, and keeps the button off when that is nothing", async () => {
    server.use(signedIn(), methods("RAZORPAY", "BARTER"), http.get(api("/cart"), () => ok(cart)));
    const { unmount } = show(form);
    expect(await screen.findByRole("radio", { name: /Pay online/ })).toBeChecked();
    expect(screen.getAllByRole("radio")).toHaveLength(1);
    unmount();
    server.use(methods());
    show(form);
    expect(await screen.findByText(/cannot take payments/)).toBeVisible();
    expect(screen.getByRole("button", { name: "Place order" })).toBeDisabled();
  });
  it("waits its turn when the shop is full, with the same key", async () => {
    const keys: (string | null)[] = [];
    server.use(signedIn(), methods("COD"), http.get(api("/cart"), () => ok(cart)), http.post(api("/payments/77/start"), () => ok({ method: "COD" })), http.post(api("/orders/checkout"), ({ request }) => {
      keys.push(request.headers.get("idempotency-key"));
      return keys.length < 3 ? HttpResponse.json({ status: 503, code: "SERVICE_UNAVAILABLE", message: "busy" }, { status: 503, headers: { "Retry-After": keys.length === 1 ? "1" : "0" } }) : ok(order, 201);
    }));
    show(form);
    await fill();
    await userEvent.click(screen.getByRole("button", { name: "Place order" }));
    expect(await screen.findByText(/Many people are checking out/)).toBeVisible();
    await waitFor(() => expect(replace).toHaveBeenCalledWith("/account/orders/77?payment=cash"), { timeout: 4000 });
    expect(keys).toHaveLength(3);
    expect(new Set(keys).size).toBe(1);
  }, 15_000);
  it("shows what is missing and moves focus there", async () => {
    server.use(methods("COD", "RAZORPAY"), signedIn(), http.get(api("/cart"), () => ok(cart)));
    show(form);
    await userEvent.click(await screen.findByRole("button", { name: "Place order" }));
    expect(await screen.findByText("Enter a 6-digit PIN code")).toBeVisible();
    expect(screen.getByLabelText("Mobile number")).toHaveFocus();
  });
  it("places one order on a double click, with one key, then ends the attempt", async () => {
    const keys: (string | null)[] = [];
    let address: unknown;
    server.use(methods("COD", "RAZORPAY"), signedIn(), http.get(api("/cart"), () => ok(cart)), http.post(api("/orders/checkout"), async ({ request }) => {
      keys.push(request.headers.get("idempotency-key")); address = await request.json(); return ok(order, 201);
    }), http.post(api("/payments/77/start"), () => ok({ method: "COD" })));
    show(form);
    await fill();
    await userEvent.dblClick(screen.getByRole("button", { name: "Place order" }));
    await waitFor(() => expect(replace).toHaveBeenCalledWith("/account/orders/77?payment=cash"));
    expect(keys).toHaveLength(1);
    expect(address).toMatchObject({ shippingAddress: { phone: "9876543210", line2: null } });
    expect(sessionStorage.getItem("checkout-key")).toBeNull();
  });
  it("keeps the key after a server error, so a retry cannot create a second order", async () => {
    server.use(methods("COD"), signedIn(), http.get(api("/cart"), () => ok(cart)), http.post(api("/orders/checkout"), () => problem(500, "INTERNAL_ERROR")));
    show(form);
    await fill();
    await userEvent.click(screen.getByRole("button", { name: "Place order" }));
    expect(await screen.findByRole("alert")).toBeVisible();
    expect(sessionStorage.getItem("checkout-key")).toMatch(/^[0-9a-f-]{36}$/);
  });
  it("puts the API's field errors next to the fields and starts a new attempt", async () => {
    server.use(methods("COD"), signedIn(), http.get(api("/cart"), () => ok(cart)), http.post(api("/orders/checkout"), () => problem(400, "VALIDATION_FAILED", { fieldErrors: [{ field: "shippingAddress.pincode", message: "We do not deliver there" }] })));
    show(form);
    await fill();
    await userEvent.click(screen.getByRole("button", { name: "Place order" }));
    expect(await screen.findByText("We do not deliver there")).toBeVisible();
    expect(sessionStorage.getItem("checkout-key")).toBeNull();
  });
  it("still opens the order when starting the payment fails", async () => {
    server.use(methods("COD", "RAZORPAY"), signedIn(), http.get(api("/cart"), () => ok(cart)), http.post(api("/orders/checkout"), () => ok(order, 201)), http.post(api("/payments/77/start"), () => problem(502, "PAYMENT_FAILED")));
    show(form);
    await fill();
    await userEvent.click(screen.getByRole("radio", { name: /Pay online/ }));
    await userEvent.click(screen.getByRole("button", { name: "Place order" }));
    await waitFor(() => expect(replace).toHaveBeenCalledWith("/account/orders/77?payment=failed"));
  });
});

describe("orders", () => {
  it("loads older orders by key", async () => {
    const many = Array.from({ length: 10 }, (_, i): Order => ({ ...order, id: 100 - i }));
    let asked = "";
    server.use(signedIn(), http.get(api("/orders"), ({ request }) => {
      const q = new URL(request.url).searchParams;
      if (!q.has("beforeId")) return ok(many);
      asked = q.toString(); return ok([{ ...order, id: 5 }]);
    }));
    show(<OrderHistory />);
    await userEvent.click(await screen.findByRole("button", { name: "Show older orders" }));
    expect(await screen.findByRole("link", { name: "Order 5" })).toBeVisible();
    expect(asked).toContain("beforeId=91");
    expect(screen.queryByRole("button", { name: "Show older orders" })).toBeNull();
  });
  it("cancels after asking", async () => {
    let now = order;
    server.use(signedIn(), ticket, methods("COD"), http.get(api("/orders/77"), () => ok(now)), http.post(api("/orders/77/cancel"), () => { now = { ...order, status: "CANCELLED" }; return ok(now); }));
    show(<OrderView initial={order} shopName="A" visit={null} />);
    await userEvent.click(screen.getByRole("button", { name: "Cancel order" }));
    await userEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Cancel order" }));
    expect(await screen.findByText("Cancelled")).toBeVisible();
  });
  it("counts as paid only when the API says so", async () => {
    let now = order;
    server.use(signedIn(), ticket, http.get(api("/orders/77"), () => ok(now)));
    show(<OrderView initial={order} shopName="A" visit="submitted" />);
    expect(screen.getByText(/Confirming your payment/)).toBeVisible();
    await waitFor(() => expect(FakeStream.all.some((s) => s.url === "/live/me/orders")).toBe(true));
    now = { ...order, status: "PAID", paymentMethod: "RAZORPAY" };
    FakeStream.all.find((s) => s.url === "/live/me/orders")?.send({ type: "order", id: 77, data: { status: "PAID" }, version: 2 });
    expect(await screen.findByText(/Payment received/)).toBeVisible();
  });
  it("lets a pending order switch to cash", async () => {
    let now = order;
    server.use(signedIn(), ticket, methods("COD", "RAZORPAY"), http.get(api("/orders/77"), () => ok(now)), http.post(api("/payments/77/start"), () => { now = { ...order, status: "PAID", paymentMethod: "COD" }; return ok({ method: "COD" }); }));
    show(<OrderView initial={order} shopName="A" visit="failed" />);
    await userEvent.click(await screen.findByRole("radio", { name: /Cash on delivery/ }));
    await userEvent.click(screen.getByRole("button", { name: "Choose cash on delivery" }));
    expect(await screen.findByText(/Order placed/)).toBeVisible();
    expect(screen.getByText("Confirmed, pay on delivery")).toBeVisible();
    expect(screen.queryByRole("button", { name: "Cancel order" })).toBeNull();
  });
  it("keeps a declined order payable", async () => {
    server.use(signedIn(), ticket, methods("RAZORPAY"), http.get(api("/orders/77"), () => ok(order)), http.post(api("/payments/77/start"), () => problem(502, "PAYMENT_FAILED")));
    show(<OrderView initial={order} shopName="A" visit="failed" />);
    expect(screen.getByText(/not paid yet/)).toBeVisible();
    const again = screen.getByRole("button", { name: "Pay now" });
    await waitFor(() => expect(again).toBeEnabled());
    await userEvent.click(again);
    expect(await screen.findByText("PAYMENT_FAILED happened")).toBeVisible();
    expect(again).toBeEnabled();
  });
});

describe("razorpay", () => {
  const start = { paymentId: 1, method: "RAZORPAY" as const, gatewayRef: "order_1", clientSecret: null, publicKey: "rzp_test_x", amountMinor: 99800, currency: "INR" };
  it.each(["submitted", "dismissed"] as const)("reports %s", async (outcome) => {
    let seen: { amount: number; order_id: string } | undefined;
    window.Razorpay = class {
      constructor(private o: ConstructorParameters<NonNullable<typeof window.Razorpay>>[0]) { seen = o; }
      open() { if (outcome === "submitted") this.o.handler(); else this.o.modal.ondismiss(); }
    };
    await expect(payWithRazorpay(start, "A")).resolves.toBe(outcome);
    expect(seen).toMatchObject({ amount: 99800, order_id: "order_1" });
    delete window.Razorpay;
  });
  it("refuses without keys", async () => { await expect(payWithRazorpay({ ...start, publicKey: null }, "A")).rejects.toThrow(/not set up/); });
});

it("says so when the API has no notifications yet", async () => {
  server.use(signedIn(), http.get(api("/notifications"), () => problem(404, "RESOURCE_NOT_FOUND")));
  show(<NotificationList />);
  expect(await screen.findByText("Notifications are not available yet")).toBeVisible();
});

it("notifications arrive live, can be read, and never link off the site", async () => {
  const read = vi.fn();
  const Stream = () => { useNotificationStream(); return null; };
  server.use(signedIn(), ticket, http.get(api("/notifications"), () => ok({ items: [{ id: 1, title: "Order 77 shipped", link: "https://evil.test", read: false, createdAt: "2026-12-23T10:00:00Z" }], page: 0, size: 20, totalItems: 1, totalPages: 1, last: true })),
    http.post(api("/notifications/1/read"), () => { read(); return new Response(null, { status: 204 }) as never; }));
  show(<><Stream /><NotificationList /></>);
  expect(await screen.findByRole("link", { name: "Order 77 shipped" })).toHaveAttribute("href", "/");
  await userEvent.click(screen.getByRole("button", { name: /Mark as read/ }));
  await waitFor(() => expect(read).toHaveBeenCalled());
  await waitFor(() => expect(FakeStream.all).toHaveLength(1));
  FakeStream.all[0]?.send({ type: "notification", id: 2, data: { title: "Refund sent", link: "//evil.test" }, version: 1 });
  expect(await screen.findByText("Refund sent")).toBeVisible();
  expect(screen.getByRole("link", { name: "View" })).toHaveAttribute("href", "/account/notifications");
});

it("joining a shop also asks for new tokens", async () => {
  const calls: string[] = [];
  server.use(http.post(api("/me/join"), () => { calls.push("join"); return new Response(null, { status: 204 }) as never; }), http.post(url("/api/session"), () => { calls.push("session"); return problem(503, "SERVICE_UNAVAILABLE"); }));
  show(<JoinShop shopName="Shop A" next="/cart" />);
  await userEvent.click(screen.getByRole("button", { name: "Join Shop A" }));
  await waitFor(() => expect(calls).toEqual(["join", "session"]));
  expect(await screen.findByText(/busy/)).toBeVisible();
});
