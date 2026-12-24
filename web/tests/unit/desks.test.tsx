import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { CreateShop, ToggleShop } from "@/features/platform";
import { AdjustStock, CategoryManager, NewProductForm, OrderActions, ProductEditor, RevenueChart } from "@/features/seller";
import { buildProduct, combinations, missingCombinations, type ProductDraft } from "@/features/seller/productForm";
import { fileProblem } from "@/features/seller/upload";
import type { AdminProduct } from "@/shared/api/types";
import { tshirt } from "./fixtures";
import { show } from "./render";
import { http, ok, problem, server, url } from "./server";
import { push, refresh } from "./setup";

const api = (path: string) => url(`/api/proxy${path}`);
const v = (value: string, swatch: string | null = null) => ({ value, swatch });
const draft: ProductDraft = {
  name: "Classic T-shirt", slug: "classic-t-shirt", categoryId: "3", description: "", attributes: [{ key: "Fabric", value: "Cotton" }, { key: "", value: "x" }],
  options: [{ name: "Size", values: [v("M"), v("L"), v("")] }, { name: "Colour", values: [v("Red", "#d32f2f")] }],
  variants: { "|m|red": { sku: "", price: "499", mrp: "699", stock: "25", include: true }, "|l|red": { sku: "TS-L", price: "499.50", mrp: "", stock: "40", include: true } },
};

describe("product draft", () => {
  it("mixes every option value", () => {
    expect(combinations(draft.options).map((c) => c.label)).toEqual(["M / Red", "L / Red"]);
    expect(combinations([])).toHaveLength(1);
  });
  it("builds the documented request", () => {
    expect(buildProduct(draft)).toEqual({ body: {
      name: "Classic T-shirt", slug: "classic-t-shirt", categoryId: 3, description: null, attributes: { Fabric: "Cotton" },
      options: [{ name: "Size", values: [{ value: "M" }, { value: "L" }] }, { name: "Colour", values: [{ value: "Red", swatch: "#d32f2f" }] }],
      variants: [
        { sku: "CLASSIC-T-SHIRT-M-RED", price: 499, mrp: 699, values: { Size: "M", Colour: "Red" }, initialStock: 25 },
        { sku: "TS-L", price: 499.5, mrp: null, values: { Size: "L", Colour: "Red" }, initialStock: 40 },
      ],
    } });
  });
  const errorsOf = (d: Partial<ProductDraft>) => { const r = buildProduct({ ...draft, ...d }); return "errors" in r ? r.errors : {}; };
  it("explains what is wrong", () => {
    expect(errorsOf({ name: "", slug: "Bad Slug", categoryId: "" })).toMatchObject({ name: "Enter a name", categoryId: "Choose a category" });
    expect(errorsOf({ variants: {} })["variant-|m|red-price"]).toMatch(/price/);
    expect(errorsOf({ variants: { ...draft.variants, "|m|red": { sku: "TS-L", price: "9", mrp: "5", stock: "1", include: true } } })["variant-|m|red-mrp"]).toMatch(/lower/);
    expect(errorsOf({ variants: { ...draft.variants, "|m|red": { sku: "TS-L", price: "9", mrp: "", stock: "1", include: true } } })["variant-|l|red-sku"]).toMatch(/twice/);
    expect(errorsOf({ options: [{ name: "Size", values: [v("M"), v("m")] }, { name: "size", values: [v("M")] }, { name: "", values: [] }] })).toMatchObject({ "option-0": "A value appears twice", "option-1": "Two options have the same name", "option-2": "Name this option or remove it" });
    expect(errorsOf({ options: [{ name: "N", values: Array.from({ length: 101 }, (_, i) => v(String(i))) }] }).variants).toMatch(/at most 100/);
  });
});

it("creates a product from the form", async () => {
  let sent: { variants?: unknown[]; slug?: string } = {};
  server.use(http.post(api("/admin/products"), async ({ request }) => { sent = (await request.json()) as typeof sent; return ok({ id: 12 }, 201); }));
  show(<NewProductForm categories={[{ id: 3, name: "T-shirts" }]} />);
  await userEvent.click(screen.getByRole("button", { name: "Create product" }));
  expect(await screen.findByRole("alert")).toHaveTextContent("Enter a name");
  await userEvent.type(screen.getByLabelText("Name"), "Plain Tee");
  await userEvent.selectOptions(screen.getByLabelText("Category"), "T-shirts");
  await userEvent.click(screen.getByRole("button", { name: "Add a detail" }));
  await userEvent.type(screen.getByLabelText("Detail 1 name"), "Fabric");
  await userEvent.type(screen.getByLabelText("Detail 1 value"), "Cotton");
  await userEvent.click(screen.getByRole("button", { name: "Add option" }));
  await userEvent.type(screen.getByLabelText("Option name"), "Size");
  await userEvent.type(screen.getByLabelText("Value 1"), "M");
  await userEvent.click(screen.getByRole("button", { name: "Add value" }));
  await userEvent.type(screen.getByLabelText("Value 2"), "L");
  const all = screen.getByRole("button", { name: "Use for all variants" }).parentElement as HTMLElement;
  await userEvent.type(within(all).getByLabelText("Price"), "299");
  await userEvent.click(within(all).getByRole("button"));
  await userEvent.click(screen.getByRole("checkbox", { name: "L" }));
  await userEvent.click(screen.getByRole("button", { name: "Create product" }));
  await waitFor(() => expect(push).toHaveBeenCalledWith("/seller/products/12"));
  expect(sent).toMatchObject({ slug: "plain-tee", variants: [{ sku: "PLAIN-TEE-M", price: 299 }] });
}, 20_000);

describe("product editor", () => {
  const product: AdminProduct = {
    id: 501, slug: tshirt.slug, name: tshirt.name, categoryId: 3, options: tshirt.options, active: true, version: 4, description: "Combed cotton", attributes: { Fabric: "Cotton" },
    images: [{ id: 70, optionValueId: null, url: "/a.webp" }, { id: 71, optionValueId: 32, url: "/b.webp" }],
    variants: tshirt.variants.map((x) => ({ ...x, label: "", active: true, version: 1, stock: 7 })),
  };
  const editor = <ProductEditor product={product} categories={[{ id: 3, name: "T-shirts" }]} />;
  it("saves details and prices with their versions", async () => {
    const sent: unknown[] = [];
    server.use(http.patch(api("/admin/products/501"), async ({ request }) => { sent.push(await request.json()); return ok({}); }), http.patch(api("/admin/variants/5001"), async ({ request }) => { sent.push(await request.json()); return ok({}); }));
    show(editor);
    await userEvent.click(screen.getByRole("checkbox", { name: "Show in the shop" }));
    await userEvent.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(sent[0]).toMatchObject({ active: false, version: 4, description: "Combed cotton", attributes: { Fabric: "Cotton" } }));
    const row = screen.getByRole("heading", { name: "L / Red" }).closest("li") as HTMLElement;
    await userEvent.clear(within(row).getByLabelText("Price"));
    await userEvent.type(within(row).getByLabelText("Price"), "900");
    await userEvent.click(within(row).getByRole("button", { name: "Save L / Red" }));
    expect(within(row).getByText(/lower than the price/)).toBeVisible();
    await userEvent.clear(within(row).getByLabelText("MRP"));
    await userEvent.click(within(row).getByRole("button", { name: "Save L / Red" }));
    await waitFor(() => expect(sent[1]).toEqual({ price: 900, mrp: 900, active: true, version: 1 }));
  });
  it("saves over a background change, but not over another person's edit", async () => {
    let theirs = false;
    const versions: number[] = [];
    server.use(http.get(api("/admin/products/501"), () => ok({ ...product, version: 6, ...(theirs && { name: "Their name" }) })),
      http.patch(api("/admin/products/501"), async ({ request }) => { const { version } = (await request.json()) as { version: number }; versions.push(version); return version === 6 ? ok({}) : problem(409, "CONCURRENT_MODIFICATION"); }));
    show(editor);
    await userEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(await screen.findByText("Changes saved")).toBeVisible();
    expect(versions).toEqual([4, 6]);
    theirs = true;
    await userEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(await screen.findByText(/changed somewhere else/)).toBeVisible();
    expect(versions).toEqual([4, 6, 4]);
  });
  it("adds a new colour for the sizes the seller keeps", async () => {
    let sent: unknown;
    server.use(http.post(api("/admin/products/501/variants"), async ({ request }) => { sent = await request.json(); return ok({}, 201); }));
    show(editor);
    await userEvent.click(screen.getByRole("button", { name: /Add size, colour/ }));
    await userEvent.click(screen.getByRole("button", { name: "Add to product" }));
    expect(screen.getByText(/Enter a new/)).toBeVisible();
    await userEvent.selectOptions(screen.getByLabelText("What is new"), tshirt.options[1]?.name ?? "");
    const field = screen.getByLabelText(/^New /);
    await userEvent.type(field, "red");
    await userEvent.click(screen.getByRole("button", { name: "Add to product" }));
    expect(screen.getByText("This product already has red")).toBeVisible();
    await userEvent.clear(field);
    await userEvent.type(field, "Green");
    await userEvent.click(screen.getByRole("checkbox", { name: "M / Green" }));
    const line = within(screen.getByRole("group", { name: "L / Green" }));
    await userEvent.clear(line.getByLabelText("Stock"));
    await userEvent.type(line.getByLabelText("Stock"), "9");
    await userEvent.click(screen.getByRole("button", { name: "Add to product" }));
    const [size, colour] = tshirt.options.map((o) => o.name) as [string, string];
    await waitFor(() => expect(sent).toMatchObject({
      options: [{ name: colour, values: [{ value: "Green", swatch: "#1f6f78" }] }],
      variants: [{ sku: "CLASSIC-T-SHIRT-L-GREEN", values: { [size]: "L", [colour]: "Green" }, initialStock: 9 }],
    }));
    expect((sent as { variants: unknown[] }).variants).toHaveLength(1);
  });
  it("finds the combinations that were never made", () => {
    expect(missingCombinations(product, 1, "").map((c) => c.label)).toEqual(["M / Blue"]);
    expect(missingCombinations(product, 1, " XL ").map((c) => c.label)).toEqual(["XL / Red", "XL / Blue"]);
  });
  it("deletes the product only after asking", async () => {
    let gone = 0;
    server.use(http.delete(api("/admin/products/501"), () => { gone++; return new Response(null, { status: 204 }) as never; }));
    show(editor);
    await userEvent.click(screen.getByRole("button", { name: "Delete product" }));
    const ask = within(await screen.findByRole("dialog"));
    expect(gone).toBe(0);
    await userEvent.click(ask.getByRole("button", { name: "Delete product" }));
    await waitFor(() => expect(push).toHaveBeenCalledWith("/seller/products"));
    expect(gone).toBe(1);
  });
  it("uploads a photo straight to storage, then confirms it", async () => {
    const steps: string[] = [];
    server.use(
      http.post(api("/admin/media/upload-url"), () => { steps.push("ticket"); return ok({ url: "http://media.test/put", headers: { "content-type": "image/png", "cache-control": "public" }, key: "k1" }); }),
      http.put("http://media.test/put", ({ request }) => { steps.push(`put ${request.headers.get("content-type")} ${request.headers.get("cache-control")}`); return new Response(null) as never; }),
      http.post(api("/admin/media/confirm"), async ({ request }) => { steps.push(JSON.stringify(await request.json())); return ok({ id: 1, url: "x" }, 201); }));
    show(editor);
    await userEvent.upload(screen.getByLabelText("Add photo for Blue"), new File(["x"], "a.png", { type: "image/png" }));
    await waitFor(() => expect(refresh).toHaveBeenCalled());
    expect(steps).toEqual(["ticket", "put image/png public", '{"productId":501,"key":"k1","optionValueId":32}']);
  });
  it("removes a photo only after asking", async () => {
    const gone: string[] = [];
    server.use(http.delete(api("/admin/media/:id"), ({ params }) => { gone.push(String(params.id)); return new Response(null, { status: 204 }) as never; }));
    show(editor);
    await userEvent.click(screen.getByRole("button", { name: "Remove Blue, photo 1" }));
    const dialog = within(await screen.findByRole("dialog"));
    expect(dialog.getByText(/Blue, photo 1 disappears/)).toBeVisible();
    expect(gone).toEqual([]);
    await userEvent.click(dialog.getByRole("button", { name: "Remove photo" }));
    expect(await screen.findByText("Photo removed")).toBeVisible();
    expect(gone).toEqual(["71"]);
  });
  it("checks type and size first", () => {
    expect(fileProblem({ type: "image/svg+xml", size: 5 })).toMatch(/JPEG/);
    expect(fileProblem({ type: "image/png", size: 11 * 1024 * 1024 })).toMatch(/10 MB/);
    expect(fileProblem({ type: "image/png", size: 0 })).toMatch(/empty/);
    expect(fileProblem({ type: "image/webp", size: 5 })).toBeNull();
  });
});

it("manages categories", async () => {
  const calls: string[] = [];
  server.use(http.post(api("/admin/categories"), () => { calls.push("add"); return ok({}, 201); }), http.patch(api("/admin/categories/1"), async ({ request }) => { calls.push(await request.text()); return ok({}); }),
    http.delete(api("/admin/categories/1"), () => problem(422, "BUSINESS_RULE_VIOLATION", { message: "This category still has products" })));
  show(<CategoryManager categories={[{ id: 1, name: "Kurtas" }]} />);
  await userEvent.type(screen.getByLabelText("New category"), "Stoles");
  await userEvent.click(screen.getByRole("button", { name: "Add" }));
  expect(await screen.findByText("Category added")).toBeVisible();
  await userEvent.click(screen.getByRole("button", { name: "Rename Kurtas" }));
  await userEvent.type(await screen.findByLabelText("Name"), " new");
  await userEvent.click(screen.getByRole("button", { name: "Rename" }));
  await waitFor(() => expect(calls).toEqual(["add", '{"name":"Kurtas new"}']));
  await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
  await userEvent.click(screen.getByRole("button", { name: "Delete Kurtas" }));
  await userEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Delete" }));
  expect(await screen.findByText("This category still has products")).toBeVisible();
});

it("adjusts stock, but not below zero", async () => {
  let sent: unknown;
  server.use(http.post(api("/admin/inventory/5001/adjust"), async ({ request }) => { sent = await request.json(); return ok({}); }));
  show(<AdjustStock row={{ variantId: 5001, productId: 501, productName: "Tee", label: "L", sku: "X", available: 3, reserved: 0, status: "LOW_STOCK" }} />);
  await userEvent.click(screen.getByRole("button", { name: "Adjust stock of Tee, L" }));
  await userEvent.click(await screen.findByRole("radio", { name: "Remove units" }));
  await userEvent.type(screen.getByLabelText("Units"), "4");
  await userEvent.click(screen.getByRole("button", { name: "Update stock" }));
  expect(screen.getByText("Only 3 can be removed")).toBeVisible();
  await userEvent.clear(screen.getByLabelText("Units"));
  await userEvent.type(screen.getByLabelText("Units"), "2");
  await userEvent.click(screen.getByRole("button", { name: "Update stock" }));
  await waitFor(() => expect(sent).toEqual({ delta: -2, reason: "New delivery" }));
});

it("moves an order forward and asks before a refund", async () => {
  const sent: string[] = [];
  server.use(http.patch(api("/admin/orders/7/status"), async ({ request }) => { sent.push(await request.text()); return ok({}); }));
  const { unmount } = show(<OrderActions orderId={7} status="PAID" paymentMethod="RAZORPAY" />);
  await userEvent.click(screen.getByRole("button", { name: "Mark as shipped" }));
  await waitFor(() => expect(sent).toEqual(['{"status":"SHIPPED"}']));
  await userEvent.click(screen.getByRole("button", { name: "Refund" }));
  expect(sent).toHaveLength(1);
  await userEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Refund" }));
  await waitFor(() => expect(sent[1]).toBe('{"status":"REFUNDED"}'));
  unmount();
  const closed = show(<OrderActions orderId={7} status="CANCELLED" paymentMethod={null} />);
  expect(screen.getByText("This order is closed.")).toBeVisible();
  closed.unmount();
  // Cash that was never collected is not "refunded".
  const cash = show(<OrderActions orderId={7} status="PAID" paymentMethod="COD" />);
  await userEvent.click(screen.getByRole("button", { name: "Cancel order" }));
  expect(await screen.findByText(/No money was collected/)).toBeVisible();
  await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Cancel order" }));
  await waitFor(() => expect(sent[2]).toBe('{"status":"CANCELLED"}'));
  cash.unmount();
  // Only the seller knows whether delivered goods came back fit for sale.
  show(<OrderActions orderId={7} status="DELIVERED" paymentMethod="COD" />);
  await userEvent.click(screen.getByRole("button", { name: "Refund" }));
  const ask = within(await screen.findByRole("dialog"));
  await userEvent.click(ask.getByRole("checkbox", { name: /can be sold again/ }));
  await userEvent.click(ask.getByRole("button", { name: "Refund" }));
  await waitFor(() => expect(sent[3]).toBe('{"status":"REFUNDED","restock":false}'));
});

it("gives the revenue chart a table, and says so when there is nothing", () => {
  const { unmount } = show(<RevenueChart days={[{ date: "2026-12-22", revenue: 1200, orders: 2 }, { date: "2026-12-23", revenue: 0, orders: 0 }]} />);
  expect(within(screen.getByRole("table", { hidden: true })).getByText("₹1,200")).toBeInTheDocument();
  unmount();
  show(<RevenueChart days={[{ date: "2026-12-22", revenue: 0, orders: 0 }]} />);
  expect(screen.getByText(/No paid orders/)).toBeVisible();
});

describe("platform", () => {
  it("creates a shop and explains a taken address", async () => {
    let taken = true;
    server.use(http.post(api("/platform/tenants"), () => (taken ? problem(409, "DUPLICATE_RESOURCE") : ok({}, 201))));
    show(<CreateShop />);
    await userEvent.click(screen.getByRole("button", { name: "Create shop" }));
    const form = within(await screen.findByRole("dialog"));
    await userEvent.click(form.getByRole("button", { name: "Create shop" }));
    expect(form.getByText("Enter the shop's name")).toBeVisible();
    await userEvent.type(form.getByLabelText("Name"), "Media");
    await userEvent.click(form.getByRole("button", { name: "Create shop" }));
    expect(form.getByText("This address is reserved for the platform")).toBeVisible();
    await userEvent.clear(form.getByLabelText("Name"));
    await userEvent.type(form.getByLabelText("Name"), "Neem House");
    expect(form.getByLabelText("Address")).toHaveValue("neem-house");
    await userEvent.click(form.getByRole("button", { name: "Create shop" }));
    expect(await form.findByText("Another shop uses this address")).toBeVisible();
    taken = false;
    await userEvent.click(form.getByRole("button", { name: "Create shop" }));
    expect(await screen.findByText("Shop created")).toBeVisible();
  });
  it("asks before closing a shop, not before opening", async () => {
    const sent: string[] = [];
    server.use(http.patch(api("/platform/tenants/t1/status"), async ({ request }) => { sent.push(await request.text()); return ok({}); }));
    const shop = { id: "t1", slug: "a", name: "A", status: "ACTIVE", plan: "PRO" as const, createdAt: "2026-12-01T00:00:00Z" };
    const { unmount } = show(<ToggleShop shop={shop} />);
    await userEvent.click(screen.getByRole("button", { name: "Close A" }));
    await userEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Close shop" }));
    await waitFor(() => expect(sent).toEqual(['{"active":false}']));
    unmount();
    show(<ToggleShop shop={{ ...shop, status: "SUSPENDED" }} />);
    await userEvent.click(screen.getByRole("button", { name: "Open A" }));
    await waitFor(() => expect(sent[1]).toBe('{"active":true}'));
  });
});
