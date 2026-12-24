/**
 * A stand-in for the API, storage and shop-realtime, used only by the browser tests and `npm run mock:api`.
 * It follows docs/api-contract.md and keeps everything in memory. The web app never starts it on its own.
 */
import { randomUUID } from "node:crypto";
import { createServer } from "node:http";
import { garment, kinds } from "./garments.mjs";

const PORT = Number(process.env.MOCK_PORT ?? 4010);
const ORIGIN = `http://localhost:${PORT}`;
const A = "11111111-1111-4111-8111-111111111111";
const B = "22222222-2222-4222-8222-222222222222";
const LOW = 5;

let nextId = 9000;
const colours = { Indigo: "#2b3f7a", Madder: "#a33a2e", Leaf: "#3f7a4d", Natural: "#e2d6bd", Charcoal: "#3c4145", Haldi: "#d99a1c" };

const catalogue = [
  ["Handloom cotton kurta", "kurta", 2, 1290, 1690, ["Indigo", "Madder", "Natural"], ["S", "M", "L", "XL"], "Woven on a pit loom in 60s cotton, with a straight cut and side slits. Softens with every wash."],
  ["Classic T-shirt", "tshirt", 1, 499, 699, ["Madder", "Indigo", "Charcoal"], ["M", "L"], "Mid-weight combed cotton with a ribbed neck that keeps its shape."],
  ["Block print stole", "stole", 3, 749, null, ["Haldi", "Leaf"], null, "Printed by hand with carved teak blocks. Small shifts in the pattern are part of the process."],
  ["Canvas market tote", "tote", 3, 399, 499, ["Natural", "Leaf"], null, "Heavy canvas with a flat base. Carries 12 kg."],
  ["Ikat cushion cover", "cushion", 4, 349, null, ["Madder", "Indigo"], ["40 cm", "50 cm"], "Yarn-dyed ikat with a hidden zip. Sold without filling."],
  ["Striped table runner", "runner", 4, 649, 799, ["Leaf", "Madder"], null, "Cotton and linen, 35 by 180 cm. Machine wash cold."],
  ["Short kurta with mandarin collar and wooden buttons", "kurta", 2, 1090, null, ["Leaf"], ["S", "M", "L"], "Hip length, made for warm days."],
  ["Heavyweight T-shirt", "tshirt", 1, 799, 999, ["Charcoal", "Natural"], ["M", "L", "XL"], "240 gsm cotton with a boxy fit."],
  ["Kantha stitch stole", "stole", 3, 1899, 2400, ["Indigo"], null, "Two layers of old cotton held together by running stitch."],
  ["Lunch tote", "tote", 3, 299, null, ["Madder"], null, "Fits a three-tier tiffin."],
  ["Floor cushion cover", "cushion", 4, 1199, null, ["Haldi"], null, "60 cm square, thick dobby weave."],
  ["Festive table runner", "runner", 4, 899, null, ["Haldi"], null, "Gold-tone border, 35 by 220 cm."],
  ["Everyday kurta", "kurta", 2, 899, 1199, ["Charcoal", "Indigo"], ["M", "L", "XL"], "A plain kurta in washed cotton."],
  ["Pocket T-shirt", "tshirt", 1, 549, null, ["Leaf"], ["M", "L"], "Chest pocket, relaxed shoulder."],
];

function makeShop(id, slug, name, settings, items) {
  const s = { id, slug, name, settings, categories: [], products: [], carts: {}, wishes: {}, orders: [], notes: {}, keys: {} };
  s.categories = [[1, "T-shirts"], [2, "Kurtas"], [3, "Bags and stoles"], [4, "For the home"]].map(([i, n]) => ({ id: i, name: n }));
  let pid = 100, vid = 5000, oid = 10, iid = 700;
  s.products = items.map(([pname, kind, categoryId, price, mrp, cols, sizes, description], n) => {
    const options = [];
    const colour = { id: oid++, name: "Colour", values: cols.map((c) => ({ id: oid++, value: c, swatch: colours[c] })) };
    if (sizes) options.push({ id: oid++, name: "Size", values: sizes.map((v) => ({ id: oid++, value: v, swatch: null })) });
    options.push(colour);
    const size = sizes ? options[0].values : [null];
    const variants = colour.values.flatMap((c, ci) => size.map((z, zi) => ({
      id: ++vid, sku: `${kind.slice(0, 2)}-${n}${z ? `-${z.value}` : ""}-${c.value}`.toUpperCase().replace(/ /g, ""), optionValueIds: [...(z ? [z.id] : []), c.id],
      price: price + zi * 50, mrp, active: true, version: 0, available: (ci + zi + n) % 7 === 4 ? 0 : (ci * 3 + zi + n) % 5 === 3 ? 3 : 40, reserved: 0,
    })));
    if (n === 10) variants.forEach((v) => { v.available = 0; });
    const img = (c, turn) => `${ORIGIN}/media/${kind}-${colours[c].slice(1)}-${turn}.webp`;
    return {
      id: ++pid, slug: pname.toLowerCase().replace(/[^a-z0-9]+/g, "-"), name: pname, categoryId, active: true, version: 0, options, variants,
      content: { description, attributes: { Fabric: "Cotton", "Made in": "India", Care: "Machine wash cold" }, },
      images: colour.values.flatMap((c) => [0, 12].map((turn) => ({ id: ++iid, optionValueId: c.id, url: img(c.value, turn) }))),
    };
  });
  return s;
}

const shops = new Map([
  [A, makeShop(A, "shop-a", "Dhaaga & Co", { tagline: "Handloom and everyday cotton from small workshops." }, catalogue)],
  [B, makeShop(B, "shop-b", "Neem House", { theme: { primaryColor: "#7a2e4d" } }, [])],
]);
const tenants = [
  { id: A, slug: "shop-a", name: "Dhaaga & Co", status: "ACTIVE", plan: "PRO", createdAt: "2026-11-02T05:30:00Z" },
  { id: B, slug: "shop-b", name: "Neem House", status: "ACTIVE", plan: "BASIC", createdAt: "2026-12-01T05:30:00Z" },
];

const status = (n) => (n <= 0 ? "OUT_OF_STOCK" : n <= LOW ? "LOW_STOCK" : "IN_STOCK");
const label = (p, v) => p.options.map((o) => o.values.find((x) => v.optionValueIds.includes(x.id))?.value).join(" / ");
const imageOf = (p, v) => { for (const id of v?.optionValueIds ?? []) { const i = p.images.find((x) => x.optionValueId === id); if (i) return i.url; } return p.images.find((x) => x.optionValueId === null)?.url ?? null; };
const contentOf = (p) => ({ ...p.content, images: p.images.filter((i) => i.optionValueId === null).map((i) => i.url),
  imagesByOptionValue: Object.fromEntries([...new Set(p.images.map((i) => i.optionValueId).filter(Boolean))].map((id) => [id, p.images.filter((i) => i.optionValueId === id).map((i) => i.url)])) });
const card = (p) => {
  const prices = p.variants.map((v) => v.price);
  return { id: p.id, slug: p.slug, name: p.name, categoryId: p.categoryId, minPrice: Math.min(...prices), maxPrice: Math.max(...prices), mrp: p.variants[0].mrp, imageUrl: imageOf(p, p.variants[0]), stock: status(Math.max(...p.variants.map((v) => v.available))) };
};
const page = (items, q) => {
  const size = Number(q.get("size") ?? 20), n = Number(q.get("page") ?? 0), total = Math.ceil(items.length / size);
  return { items: items.slice(n * size, (n + 1) * size), page: n, size, totalItems: items.length, totalPages: total, last: n + 1 >= total };
};
class Fail extends Error { constructor(s, code, message, extra = {}) { super(message); Object.assign(this, { s, code, extra }); } }
const missing = () => { throw new Fail(404, "RESOURCE_NOT_FOUND", "Not found"); };

const find = (s, variantId) => { for (const p of s.products) { const v = p.variants.find((x) => x.id === Number(variantId)); if (v) return { p, v }; } return missing(); };
const round = (n) => Math.round(n * 100) / 100;
function cartView(s, sub) {
  const c = (s.carts[sub] ??= { version: 0, items: new Map() });
  const lines = [...c.items].map(([id, quantity]) => {
    const { p, v } = find(s, id);
    return { variantId: id, productId: p.id, productSlug: p.slug, productName: p.name, label: label(p, v), imageUrl: imageOf(p, v), unitPrice: v.price, mrp: v.mrp, quantity, lineTotal: round(v.price * quantity), stock: status(v.available), sellable: p.active && v.active };
  });
  return { version: c.version, lines, subtotal: round(lines.reduce((t, l) => t + l.lineTotal, 0)), itemCount: lines.reduce((t, l) => t + l.quantity, 0) };
}
const wishView = (s, sub) => [...(s.wishes[sub] ??= new Map())].map(([id, addedAt]) => {
  const { p, v } = find(s, id);
  return { variantId: id, productId: p.id, productSlug: p.slug, productName: p.name, label: label(p, v), imageUrl: imageOf(p, v), price: v.price, mrp: v.mrp, stock: status(v.available), sellable: p.active && v.active, addedAt };
});
const orderView = ({ sub: _s, customerEmail: _e, ...o }) => o;

const streams = new Set();
const push = (channel, message) => { for (const s of streams) if (s.channel === channel) s.res.write(`event: update\ndata: ${JSON.stringify(message)}\n\n`); };
let version = 1;
const stockPush = (s, p, v) => push(`${s.id}:product:${p.id}`, { type: "stock", id: v.id, data: { status: status(v.available) }, version: version++ });

function setOrder(s, o, to) {
  o.status = to;
  push(`${s.id}:orders:${o.sub}`, { type: "order", id: o.id, data: { status: to }, version: version++ });
  const n = { id: ++nextId, title: `Order ${o.id} is now ${to.toLowerCase().replace("_", " ")}`, link: `/orders/${o.id}`, read: false, createdAt: new Date().toISOString() };
  (s.notes[o.sub] ??= []).unshift(n);
  push(`${s.id}:notifications:${o.sub}`, { type: "notification", id: n.id, data: { title: n.title, link: n.link }, version: version++ });
}

const adminRow = (p) => { const c = card(p); return { id: p.id, slug: p.slug, name: p.name, categoryId: p.categoryId, active: p.active, version: p.version, minPrice: c.minPrice, maxPrice: c.maxPrice, imageUrl: c.imageUrl, variantCount: p.variants.length, totalStock: p.variants.reduce((t, v) => t + v.available, 0) }; };
const adminVariant = (p, v) => ({ id: v.id, sku: v.sku, label: label(p, v), optionValueIds: v.optionValueIds, price: v.price, mrp: v.mrp, active: v.active, stock: v.available, version: v.version });
const adminProduct = (p) => ({ id: p.id, slug: p.slug, name: p.name, categoryId: p.categoryId, active: p.active, version: p.version, options: p.options, variants: p.variants.map((v) => adminVariant(p, v)), ...p.content, images: p.images });
const publicProduct = (p) => ({ id: p.id, slug: p.slug, name: p.name, categoryId: p.categoryId, options: p.options, content: contentOf(p), defaultVariantId: (p.variants.find((v) => v.available > 0) ?? p.variants[0]).id,
  variants: p.variants.filter((v) => v.active).map((v) => ({ id: v.id, sku: v.sku, optionValueIds: v.optionValueIds, price: v.price, mrp: v.mrp, stock: status(v.available) })) });

const routes = [];
const on = (method, path, access, run) => routes.push({ method, re: new RegExp(`^${path.replace(/:\w+/g, "([^/]+)")}$`), access, run });

on("GET", "/api/shop", "public", ({ s }) => ({ id: s.id, slug: s.slug, name: s.name, settings: s.settings }));
on("GET", "/api/categories", "public", ({ s }) => s.categories);
on("GET", "/api/products", "public", ({ s, q }) => {
  let l = s.products.filter((p) => p.active && (!q.get("category") || p.categoryId === Number(q.get("category")))).map(card);
  if (q.get("sort") === "price_asc") l = l.sort((a, b) => a.minPrice - b.minPrice);
  if (q.get("sort") === "price_desc") l = l.sort((a, b) => b.minPrice - a.minPrice);
  return page(l, q);
});
on("GET", "/api/search", "public", ({ s, q }) => page(s.products.filter((p) => p.active && p.name.toLowerCase().includes((q.get("q") ?? "").toLowerCase()) && (!q.get("category") || p.categoryId === Number(q.get("category")))).map(card), q));
on("GET", "/api/products/:id/stock", "public", ({ s, a }) => Object.fromEntries((s.products.find((p) => p.id === Number(a[0])) ?? missing()).variants.map((v) => [v.id, status(v.available)])));
on("GET", "/api/products/:slug", "public", ({ s, a }) => publicProduct(s.products.find((p) => p.active && p.slug === a[0]) ?? missing()));

on("GET", "/api/me", "CUSTOMER", ({ u }) => ({ customerId: 1, email: u.email, roles: u.roles }));
on("POST", "/api/me/join", "any", () => undefined);
on("GET", "/api/cart", "CUSTOMER", ({ s, u }) => cartView(s, u.sub));
on("POST", "/api/cart/items", "CUSTOMER", ({ s, u, body }) => {
  const { v } = find(s, body.variantId); cartView(s, u.sub); const c = s.carts[u.sub];
  const want = (c.items.get(v.id) ?? 0) + body.quantity;
  if (want > v.available) throw new Fail(422, "INSUFFICIENT_STOCK", `Only ${v.available} left`);
  c.items.set(v.id, want); c.version++; return cartView(s, u.sub);
});
on("PATCH", "/api/cart/items/:id", "CUSTOMER", ({ s, u, a, body }) => {
  const c = s.carts[u.sub]; if (c.version !== body.version) throw new Fail(409, "CONCURRENT_MODIFICATION", "The cart changed");
  c.items.set(Number(a[0]), body.quantity); c.version++; return cartView(s, u.sub);
});
on("DELETE", "/api/cart/items/:id", "CUSTOMER", ({ s, u, a }) => { const c = s.carts[u.sub]; c.items.delete(Number(a[0])); c.version++; return cartView(s, u.sub); });
on("GET", "/api/wishlist", "CUSTOMER", ({ s, u }) => wishView(s, u.sub));
on("PUT", "/api/wishlist/:id", "CUSTOMER", ({ s, u, a }) => { find(s, a[0]); wishView(s, u.sub); s.wishes[u.sub].set(Number(a[0]), new Date().toISOString()); return wishView(s, u.sub); });
on("DELETE", "/api/wishlist/:id", "CUSTOMER", ({ s, u, a }) => { s.wishes[u.sub]?.delete(Number(a[0])); });
on("POST", "/api/wishlist/:id/move-to-cart", "CUSTOMER", ({ s, u, a }) => { const { v } = find(s, a[0]); cartView(s, u.sub); s.wishes[u.sub]?.delete(v.id); const c = s.carts[u.sub]; c.items.set(v.id, (c.items.get(v.id) ?? 0) + 1); c.version++; return cartView(s, u.sub); });

on("POST", "/api/orders/checkout", "CUSTOMER", ({ s, u, body, req }) => {
  const key = req.headers["idempotency-key"]; if (!key) throw new Fail(400, "VALIDATION_FAILED", "Idempotency-Key is required");
  const known = s.keys[u.sub + key]; if (known) return { created: orderView(known) };
  if (!/^[1-9]\d{5}$/.test(body.shippingAddress?.pincode ?? "")) throw new Fail(400, "VALIDATION_FAILED", "Check the address", { fieldErrors: [{ field: "shippingAddress.pincode", message: "Enter a 6-digit PIN code" }] });
  const cart = cartView(s, u.sub); if (!cart.lines.length) throw new Fail(422, "BUSINESS_RULE_VIOLATION", "The cart is empty");
  for (const l of cart.lines) { const { v } = find(s, l.variantId); if (v.available < l.quantity) throw new Fail(422, "INSUFFICIENT_STOCK", `Only ${v.available} left`); }
  for (const l of cart.lines) { const { p, v } = find(s, l.variantId); v.available -= l.quantity; v.reserved += l.quantity; stockPush(s, p, v); }
  const o = { id: ++nextId, status: "PENDING_PAYMENT", paymentMethod: null, total: cart.subtotal, currency: "INR", createdAt: new Date().toISOString(), shippingAddress: body.shippingAddress, sub: u.sub, customerEmail: u.email,
    lines: cart.lines.map((l) => ({ variantId: l.variantId, productName: l.productName, variantLabel: l.label, unitPrice: l.unitPrice, quantity: l.quantity })) };
  s.orders.unshift(o); s.keys[u.sub + key] = o; s.carts[u.sub].items.clear(); s.carts[u.sub].version++;
  return { created: orderView(o) };
});
on("GET", "/api/orders", "CUSTOMER", ({ s, u, q }) => { let l = s.orders.filter((o) => o.sub === u.sub); if (q.get("beforeId")) l = l.filter((o) => o.id < Number(q.get("beforeId"))); return l.slice(0, Number(q.get("limit") ?? 10)).map(orderView); });
const mine = (s, u, id) => s.orders.find((o) => o.id === Number(id) && o.sub === u.sub) ?? missing();
on("GET", "/api/orders/:id", "CUSTOMER", ({ s, u, a }) => orderView(mine(s, u, a[0])));
on("POST", "/api/orders/:id/cancel", "CUSTOMER", ({ s, u, a }) => { const o = mine(s, u, a[0]); if (o.status !== "PENDING_PAYMENT") throw new Fail(422, "BUSINESS_RULE_VIOLATION", "A paid order cannot be cancelled here"); setOrder(s, o, "CANCELLED"); return orderView(o); });
on("GET", "/api/payments/methods", "CUSTOMER", () => ["COD", "RAZORPAY"]);
on("POST", "/api/payments/:id/start", "CUSTOMER", ({ s, u, a, body }) => {
  const o = mine(s, u, a[0]);
  if (o.status !== "PENDING_PAYMENT") throw new Fail(422, "BUSINESS_RULE_VIOLATION", "This order is not waiting for a payment");
  if (body.method === "RAZORPAY") throw new Fail(502, "PAYMENT_FAILED", "The payment provider did not accept the payment");
  o.paymentMethod = "COD"; setOrder(s, o, "PAID");
  return { paymentId: ++nextId, method: body.method, gatewayRef: `COD-${o.id}`, clientSecret: null, publicKey: null, amountMinor: Math.round(o.total * 100), currency: "INR" };
});
on("GET", "/api/notifications", "CUSTOMER", ({ s, u, q }) => page(s.notes[u.sub] ?? [], q));
on("POST", "/api/notifications/:id/read", "CUSTOMER", ({ s, u, a }) => { const n = s.notes[u.sub]?.find((x) => x.id === Number(a[0])); if (n) n.read = true; });

const product = (s, id) => s.products.find((p) => p.id === Number(id)) ?? missing();
on("GET", "/api/admin/products", "SHOP_ADMIN", ({ s, q }) => page(s.products.filter((p) => p.name.toLowerCase().includes((q.get("q") ?? "").toLowerCase())).map(adminRow), q));
on("GET", "/api/admin/products/:id", "SHOP_ADMIN", ({ s, a }) => adminProduct(product(s, a[0])));
on("POST", "/api/admin/products", "SHOP_ADMIN", ({ s, body }) => {
  if (s.products.some((p) => p.slug === body.slug)) throw new Fail(409, "DUPLICATE_RESOURCE", "Slug already exists");
  const options = body.options.map((o) => ({ id: ++nextId, name: o.name, values: o.values.map((v) => ({ id: ++nextId, value: v.value, swatch: v.swatch ?? null })) }));
  const p = { id: ++nextId, slug: body.slug, name: body.name, categoryId: body.categoryId, active: true, version: 0, options, content: { description: body.description, attributes: body.attributes }, images: [],
    variants: body.variants.map((v) => ({ id: ++nextId, sku: v.sku, price: v.price, mrp: v.mrp, active: true, version: 0, available: v.initialStock, reserved: 0, optionValueIds: options.map((o) => o.values.find((x) => x.value === v.values[o.name]).id) })) };
  s.products.unshift(p); return { created: adminProduct(p) };
});
on("DELETE", "/api/admin/products/:id", "SHOP_ADMIN", ({ s, a }) => { const p = product(s, a[0]); s.products = s.products.filter((x) => x !== p); });
on("POST", "/api/admin/products/:id/variants", "SHOP_ADMIN", ({ s, a, body }) => {
  const p = product(s, a[0]);
  for (const o of body.options) p.options.find((x) => x.name === o.name).values.push(...o.values.map((v) => ({ id: ++nextId, value: v.value, swatch: v.swatch ?? null })));
  p.variants.push(...body.variants.map((v) => ({ id: ++nextId, sku: v.sku, price: v.price, mrp: v.mrp, active: true, version: 0, available: v.initialStock, reserved: 0, optionValueIds: p.options.map((o) => o.values.find((x) => x.value === v.values[o.name]).id) })));
  p.version++; return { created: adminProduct(p) };
});
const versioned = (row, body, fields) => { if (row.version !== body.version) throw new Fail(409, "CONCURRENT_MODIFICATION", "Changed elsewhere"); for (const f of fields) if ((body[f] ?? null) !== null) row[f] = body[f]; row.version++; };
on("PATCH", "/api/admin/products/:id", "SHOP_ADMIN", ({ s, a, body }) => { const p = product(s, a[0]); versioned(p, body, ["name", "categoryId", "active"]); Object.assign(p.content, { description: body.description, attributes: body.attributes }); return adminProduct(p); });
on("PATCH", "/api/admin/variants/:id", "SHOP_ADMIN", ({ s, a, body }) => { const { p, v } = find(s, a[0]); versioned(v, body, ["price", "mrp", "active"]); return adminVariant(p, v); });
on("POST", "/api/admin/categories", "SHOP_ADMIN", ({ s, body }) => { if (s.categories.some((c) => c.name === body.name)) throw new Fail(409, "DUPLICATE_RESOURCE", "This category already exists"); const c = { id: ++nextId, name: body.name }; s.categories.push(c); return { created: c }; });
on("PATCH", "/api/admin/categories/:id", "SHOP_ADMIN", ({ s, a, body }) => { const c = s.categories.find((x) => x.id === Number(a[0])) ?? missing(); c.name = body.name; return c; });
on("DELETE", "/api/admin/categories/:id", "SHOP_ADMIN", ({ s, a }) => { if (s.products.some((p) => p.categoryId === Number(a[0]))) throw new Fail(422, "BUSINESS_RULE_VIOLATION", "This category still has products"); s.categories = s.categories.filter((c) => c.id !== Number(a[0])); });
const stockRow = (p, v) => ({ variantId: v.id, productId: p.id, productName: p.name, label: label(p, v), sku: v.sku, available: v.available, reserved: v.reserved, status: status(v.available) });
on("GET", "/api/admin/inventory", "STAFF", ({ s, q }) => page(s.products.flatMap((p) => p.variants.map((v) => stockRow(p, v))).filter((r) => q.get("lowStock") !== "true" || r.status !== "IN_STOCK"), q));
on("POST", "/api/admin/inventory/:id/adjust", "STAFF", ({ s, a, body }) => { const { p, v } = find(s, a[0]); if (v.available + body.delta < 0) throw new Fail(422, "BUSINESS_RULE_VIOLATION", "Not enough stock"); v.available += body.delta; stockPush(s, p, v); return stockRow(p, v); });
on("POST", "/api/admin/media/upload-url", "SHOP_ADMIN", ({ s, body }) => { const key = `tenants/${s.id}/products/${body.productId}/${randomUUID()}`; return { url: `${ORIGIN}/upload/${key}`, headers: { "content-type": body.contentType, "cache-control": "public, max-age=31536000, immutable" }, key }; });
on("POST", "/api/admin/media/confirm", "SHOP_ADMIN", ({ s, body }) => {
  const p = product(s, body.productId), url = `${ORIGIN}/upload/${body.key}`; if (!uploads.has(body.key)) missing();
  const image = { id: ++nextId, optionValueId: body.optionValueId ?? null, url }; p.images.push(image); return { created: { id: image.id, url } };
});
on("DELETE", "/api/admin/media/:id", "SHOP_ADMIN", ({ s, a }) => { const p = s.products.find((x) => x.images.some((i) => i.id === Number(a[0]))) ?? missing(); p.images = p.images.filter((i) => i.id !== Number(a[0])); });
on("GET", "/api/admin/orders", "STAFF", ({ s, q }) => page(s.orders.filter((o) => !q.get("status") || o.status === q.get("status")).map(({ sub: _s, ...o }) => o), q));
on("GET", "/api/admin/orders/:id", "STAFF", ({ s, a }) => { const { sub: _s, ...o } = s.orders.find((x) => x.id === Number(a[0])) ?? missing(); return o; });
on("PATCH", "/api/admin/orders/:id/status", "STAFF", ({ s, a, body }) => { const o = s.orders.find((x) => x.id === Number(a[0])) ?? missing(); setOrder(s, o, body.status); return o; });
on("GET", "/api/admin/summary", "SHOP_ADMIN", ({ s }) => {
  const days = Array.from({ length: 14 }, (_, i) => { const d = new Date(Date.now() - (13 - i) * 864e5); const orders = (i * 7) % 11; return { date: d.toISOString().slice(0, 10), orders, revenue: orders * 640 + (i % 4) * 130 }; });
  return { ordersToday: days.at(-1).orders, revenueToday: days.at(-1).revenue, pendingOrders: s.orders.filter((o) => o.status === "PENDING_PAYMENT").length, lowStockVariants: s.products.flatMap((p) => p.variants).filter((v) => v.available <= LOW).length, revenueByDay: days };
});
on("GET", "/api/platform/summary", "PLATFORM_ADMIN", () => ({ shops: tenants.length, activeShops: tenants.filter((t) => t.status === "ACTIVE").length, ordersToday: 41, revenueToday: 38250.5 }));
on("GET", "/api/platform/tenants", "PLATFORM_ADMIN", ({ q }) => page(tenants, q));
on("POST", "/api/platform/tenants", "PLATFORM_ADMIN", ({ body }) => {
  if (tenants.some((t) => t.slug === body.slug)) throw new Fail(409, "DUPLICATE_RESOURCE", "Slug taken");
  const t = { id: randomUUID(), slug: body.slug, name: body.name, status: "ACTIVE", plan: body.plan, createdAt: new Date().toISOString() }; tenants.push(t); return { created: t };
});
on("PATCH", "/api/platform/tenants/:id/status", "PLATFORM_ADMIN", ({ a, body }) => { const t = tenants.find((x) => x.id === a[0]) ?? missing(); t.status = body.active ? "ACTIVE" : "SUSPENDED"; return t; });

/** Claims are read without a signature check: this server only ever sees test tokens. */
const claims = (req) => { const t = req.headers.authorization?.slice(7).split(".")[1]; return t ? JSON.parse(Buffer.from(t, "base64url")) : null; };
const cookieClaims = (req) => { const t = /live_ticket=[^.]+\.([^.]+)/.exec(req.headers.cookie ?? "")?.[1]; return t ? JSON.parse(Buffer.from(t, "base64url")) : null; };
function allow(access, u, tenant) {
  if (access === "public") return;
  if (!u) throw new Fail(401, "UNAUTHORIZED", "Sign in");
  if (access === "any") return;
  const ok = access === "STAFF" ? u.roles.some((r) => r === "SHOP_ADMIN" || r === "SHOP_STAFF") : u.roles.includes(access);
  if (!ok || (access !== "PLATFORM_ADMIN" && u.tenant !== tenant)) throw new Fail(403, "FORBIDDEN", "Not allowed");
}
const hits = {};
const uploads = new Map(), pictures = new Map();
const json = (res, s, body) => { res.writeHead(s, { "Content-Type": "application/json" }); res.end(body === undefined ? undefined : JSON.stringify(body)); };

createServer(async (req, res) => {
  const url = new URL(req.url, ORIGIN), path = decodeURIComponent(url.pathname);
  const chunks = []; for await (const c of req) chunks.push(c);
  const raw = Buffer.concat(chunks);
  try {
    hits[path] = (hits[path] ?? 0) + 1;
    if (path === "/hits") return json(res, 200, hits);
    if (path === "/health") return json(res, 200, { status: "UP" });
    if (path.startsWith("/media/")) {
      const m = /^\/media\/(\w+)-([0-9a-f]{6})-(-?\d+)\.webp$/.exec(path); if (!m || !kinds.includes(m[1])) return json(res, 404, {});
      if (!pictures.has(path)) pictures.set(path, await garment(m[1], `#${m[2]}`, Number(m[3])));
      res.writeHead(200, { "Content-Type": "image/webp" }); return res.end(pictures.get(path));
    }
    if (path.startsWith("/upload/")) {
      const key = path.slice(8); const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "PUT", "Access-Control-Allow-Headers": "*" };
      if (req.method === "OPTIONS") { res.writeHead(204, cors); return res.end(); }
      if (req.method === "PUT") { if ((req.headers["content-type"] ?? "").includes(",")) { res.writeHead(403, cors); return res.end(); } // as real storage does when the signed type differs
        uploads.set(key, { raw, type: req.headers["content-type"] }); res.writeHead(200, cors); return res.end(); }
      const u = uploads.get(key); if (!u) return json(res, 404, {}); res.writeHead(200, { "Content-Type": u.type }); return res.end(u.raw);
    }
    if (path.startsWith("/live/")) {
      const [, , kind, what] = path.split("/"); const c = kind === "me" ? cookieClaims(req) : null;
      if (kind === "me" && (!c || c.aud !== "shop-live")) return json(res, 401, {});
      res.writeHead(200, { "Content-Type": "text/event-stream", "Cache-Control": "no-cache" }); res.write(": open\n\n");
      const stream = { res, channel: kind === "me" ? `${c.tenant}:${what}:${c.sub}` : `${url.searchParams.get("tenant")}:product:${what}` };
      streams.add(stream); req.socket.on("close", () => streams.delete(stream)); return;
    }
    if (path === "/api/internal/shops") {
      const slug = (url.searchParams.get("host") ?? "").split(".")[0]; const t = tenants.find((x) => x.slug === slug && x.status === "ACTIVE") ?? missing();
      if (!shops.has(t.id)) shops.set(t.id, makeShop(t.id, t.slug, t.name, {}, []));
      const s = shops.get(t.id); return json(res, 200, { data: { id: s.id, slug: s.slug, name: s.name, settings: s.settings } });
    }
    if (!req.headers["x-internal-token"]) throw new Fail(403, "FORBIDDEN", "Missing internal token");
    for (const r of routes) {
      const m = r.method === req.method && r.re.exec(path); if (!m) continue;
      const u = claims(req), tenant = req.headers["x-tenant-id"], s = shops.get(tenant); allow(r.access, u, tenant);
      if (!s && r.access !== "PLATFORM_ADMIN") missing();
      const data = r.run({ s, u, a: m.slice(1), q: url.searchParams, body: raw.length ? JSON.parse(raw) : {}, req });
      if (data === undefined) { res.writeHead(204); return res.end(); }
      return json(res, data?.created ? 201 : 200, { success: true, message: null, data: data?.created ?? data, timestamp: new Date().toISOString() });
    }
    missing();
  } catch (e) {
    if (!(e instanceof Fail)) console.error(e);
    json(res, e.s ?? 500, { status: e.s ?? 500, code: e.code ?? "INTERNAL_ERROR", message: e.message, path, traceId: null, fieldErrors: null, details: null, ...e.extra });
  }
}).listen(PORT, () => console.log(`Mock API on ${ORIGIN}. Test data only.`));
