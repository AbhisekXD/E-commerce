import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { CategoryFilter, ProductGrid, ProductView } from "@/features/catalog";
import { AccountNav } from "@/features/shell";
import type { ProductCard } from "@/shared/api/types";
import { Figures } from "@/shared/ui";
import { cart, tshirt } from "./fixtures";
import { show } from "./render";
import { http, ok, problem, server, signedIn, url } from "./server";

const api = (path: string) => url(`/api/proxy${path}`);
const card: ProductCard = { id: 501, slug: "crew-tee", name: "Crew Tee", categoryId: 1, minPrice: 499, maxPrice: 549, mrp: null, imageUrl: null, stock: "IN_STOCK" };

describe("quick add", () => {
  it("lets a buyer choose and add without leaving the list", async () => {
    let sent: unknown;
    server.use(signedIn(), http.get(api("/products/crew-tee"), () => ok(tshirt)),
      http.post(api("/cart/items"), async ({ request }) => { sent = await request.json(); return ok(cart); }));
    show(<ProductGrid products={[card]} />);
    await userEvent.click(screen.getByRole("button", { name: "Quick add Crew Tee" }));
    const sheet = await screen.findByRole("dialog", { name: "Crew Tee" });
    await userEvent.click(await within(sheet).findByRole("radio", { name: "Blue" }));
    expect(within(sheet).getByText("₹549")).toBeVisible();
    await userEvent.click(within(sheet).getByRole("button", { name: "Add to cart" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(sent).toEqual({ variantId: 5003, quantity: 1 });
  });
  it("says when the product cannot be loaded", async () => {
    server.use(signedIn(null), http.get(api("/products/crew-tee"), () => problem(404, "RESOURCE_NOT_FOUND")));
    show(<ProductGrid products={[card]} />);
    await userEvent.click(screen.getByRole("button", { name: "Quick add Crew Tee" }));
    expect(await within(await screen.findByRole("dialog")).findByRole("alert")).toBeVisible();
  });
  it("is not offered for a product that is sold out", () => {
    show(<ProductGrid products={[{ ...card, stock: "OUT_OF_STOCK" }]} />);
    expect(screen.queryByRole("button", { name: /Quick add/ })).toBeNull();
  });
});

it("changes the photo and opens it whole", async () => {
  server.use(signedIn(null), http.get(api("/products/501/stock"), () => ok({})));
  const page = { ...tshirt, content: { description: null, attributes: null, images: ["/a.jpg", "/b.jpg"], imagesByOptionValue: {} } };
  show(<ProductView page={page} crumbs={null} shopId="s1">More</ProductView>);
  await userEvent.click(screen.getByRole("button", { name: "Show photo 2" }));
  expect(screen.getByRole("img", { name: /photo 2 of 2/ })).toBeVisible();
  await userEvent.click(screen.getByRole("button", { name: "See the whole photo" }));
  expect(within(await screen.findByRole("dialog", { name: page.name })).getByRole("img", { name: /photo 2 of 2/ })).toBeVisible();
});

it("marks the chosen category and hides a filter with one choice", () => {
  const categories = [{ id: 1, name: "Kurtas" }, { id: 2, name: "Bags" }] as Parameters<typeof CategoryFilter>[0]["categories"];
  const href = (id: number | undefined) => `/search?category=${id ?? "all"}`;
  const { unmount } = show(<CategoryFilter categories={categories} current={2} href={href} />);
  expect(screen.getByRole("link", { name: "Bags" })).toHaveAttribute("aria-current", "true");
  expect(screen.getByRole("link", { name: "Everything" })).toHaveAttribute("href", "/search?category=all");
  unmount();
  show(<CategoryFilter categories={categories.slice(0, 1)} current={undefined} href={href} />);
  expect(screen.queryByRole("navigation")).toBeNull();
});

it("links the pages of an account", () => {
  show(<AccountNav />);
  expect(within(screen.getByRole("navigation", { name: "Your account" })).getAllByRole("link").map((l) => l.getAttribute("href"))).toEqual(["/account/orders", "/wishlist", "/account/notifications"]);
});

it("links a figure only when it leads somewhere", () => {
  const { container } = show(<Figures items={[{ label: "Orders today", value: "4" }, { label: "Low stock", value: "2", href: "/seller/inventory" }]} />);
  expect(within(container).getByText("Orders today").querySelector("a")).toBeNull();
  expect(screen.getByRole("link", { name: "Low stock" })).toHaveAttribute("href", "/seller/inventory");
});
