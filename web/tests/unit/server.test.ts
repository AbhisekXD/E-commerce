// @vitest-environment node
import { createHmac } from "node:crypto";
import { encode } from "next-auth/jwt";
import { jwtVerify, SignJWT } from "jose";
import { beforeAll, describe, expect, it, vi } from "vitest";
import { changesCatalog, proxiedPath, sameOrigin } from "@/shared/server/proxy";
import { signLiveTicket, validSignature } from "@/shared/server/signatures";
import { http, ok, problem, server } from "./server";

const jar: { headers: Headers } = { headers: new Headers() };
vi.mock("next/headers", () => ({ headers: () => Promise.resolve(jar.headers) }));

const SECRET = "test-only-".repeat(4);
const API = "http://api.internal.test", KC = "http://keycloak.test/realms/shop";
const SHOP = "11111111-1111-4111-8111-111111111111";
beforeAll(() => {
  for (const [k, v] of Object.entries({
    API_INTERNAL_URL: API, INTERNAL_API_TOKEN: "internal", AUTH_SECRET: SECRET, KEYCLOAK_ISSUER: KC, KEYCLOAK_CLIENT_ID: "shop-web",
    KEYCLOAK_CLIENT_SECRET: "test", LIVE_TICKET_SECRET: SECRET, REVALIDATE_SECRET: SECRET, MEDIA_ORIGIN: "http://media.test",
  })) vi.stubEnv(k, v);
});
const access = (claims: object) => new SignJWT({ ...claims }).setProtectedHeader({ alg: "HS256" }).setSubject("u-1").sign(new TextEncoder().encode(SECRET));
async function cookieFor(claims: object, expiresAt = Date.now() + 300_000, refreshToken: string = crypto.randomUUID()) {
  const token = await encode({ secret: SECRET, salt: "authjs.session-token", token: { accessToken: await access(claims), refreshToken, expiresAt } });
  return new Headers({ cookie: `authjs.session-token=${token}` });
}

describe("proxy rules", () => {
  it("passes known areas", () => expect(proxiedPath(["cart", "items", "5001"])).toBe("/api/cart/items/5001"));
  it.each([[["internal", "shops"]], [["payments", "webhooks", "RAZORPAY"]], [["cart", "..", "internal"]], [["cart", "a/b"]], [["cart", ""]], [[]], [["constructor"]]])(
    "refuses %j", (path) => expect(proxiedPath(path)).toBeNull());
  it("knows which writes change what the shop shows", () => {
    expect(changesCatalog("PATCH", "/api/admin/products/5")).toBe(true);
    expect(changesCatalog("DELETE", "/api/admin/media/9")).toBe(true);
    expect(changesCatalog("GET", "/api/admin/products")).toBe(false);
    expect(changesCatalog("POST", "/api/admin/media/upload-url")).toBe(false);
    expect(changesCatalog("PATCH", "/api/admin/orders/5/status")).toBe(false);
  });
  it("accepts writes from the same host only", () => {
    const h = (origin?: string) => new Headers({ host: "shop-a.localhost:3000", ...(origin && { origin }) });
    expect(sameOrigin("GET", h())).toBe(true);
    expect(sameOrigin("POST", h("http://shop-a.localhost:3000"))).toBe(true);
    expect(sameOrigin("POST", h("http://shop-b.localhost:3000"))).toBe(false);
    expect(sameOrigin("POST", h())).toBe(false);
    expect(sameOrigin("POST", h("null"))).toBe(false);
  });
});

describe("signatures", () => {
  it("checks the HMAC of the raw body", () => {
    const sig = createHmac("sha256", SECRET).update("{}").digest("hex");
    expect(validSignature("{}", sig, SECRET)).toBe(true);
    expect(validSignature("{ }", sig, SECRET)).toBe(false);
    expect(validSignature("{}", null, SECRET)).toBe(false);
    expect(validSignature("{}", "abc", SECRET)).toBe(false);
  });
  it("issues a two-minute ticket for one shop", async () => {
    const { payload } = await jwtVerify(await signLiveTicket("u-1", SHOP, SECRET), new TextEncoder().encode(SECRET), { audience: "shop-live" });
    expect(payload).toMatchObject({ sub: "u-1", tenant: SHOP });
    expect((payload.exp ?? 0) - (payload.iat ?? 0)).toBe(120);
  });
});

describe("shop for a host", () => {
  it("asks once, remembers the answer, and survives an outage", async () => {
    const { shopForHost, hostName } = await import("@/shared/server/tenant");
    expect(hostName("Shop-A.localhost:3000")).toBe("shop-a.localhost");
    expect(hostName("a/../b")).toBeNull();
    const calls = vi.fn();
    server.use(http.get(`${API}/api/internal/shops`, ({ request }) => {
      calls(request.headers.get("x-internal-token"));
      return new URL(request.url).searchParams.get("host") === "shop-a.localhost" ? ok({ id: SHOP, slug: "shop-a", name: "A", settings: {} }) : problem(404, "RESOURCE_NOT_FOUND");
    }));
    expect((await shopForHost("shop-a.localhost:3000"))?.id).toBe(SHOP);
    expect((await shopForHost("shop-a.localhost"))?.id).toBe(SHOP);
    expect(calls).toHaveBeenCalledExactlyOnceWith("internal");
    expect(await shopForHost("nobody.localhost")).toBeNull();
    server.use(http.get(`${API}/api/internal/shops`, () => problem(500, "INTERNAL_ERROR")));
    await expect(shopForHost("new.localhost")).rejects.toMatchObject({ code: "INTERNAL_ERROR" });
    vi.useFakeTimers({ now: Date.now() + 120_000, toFake: ["Date"] });
    expect((await shopForHost("shop-a.localhost"))?.id).toBe(SHOP);
    vi.useRealTimers();
  });
});

describe("session", () => {
  it("reads who is signed in from the encrypted cookie", async () => {
    const { sessionFrom } = await import("@/shared/server/session");
    const h = await cookieFor({ roles: ["CUSTOMER"], tenant: SHOP, email: "a@shop.test" });
    expect(await sessionFrom(h)).toMatchObject({ subject: "u-1", roles: ["CUSTOMER"], tenant: SHOP, email: "a@shop.test", name: null });
    expect(await sessionFrom(new Headers())).toBeNull();
    expect(await sessionFrom(new Headers({ cookie: "authjs.session-token=tampered" }))).toBeNull();
  });
  it("refreshes once for parallel requests, and ends when Keycloak says no", async () => {
    const { sessionFrom } = await import("@/shared/server/session");
    const calls = vi.fn();
    server.use(http.post(`${KC}/protocol/openid-connect/token`, async () => { calls(); return Response.json({ access_token: await access({ roles: ["SHOP_ADMIN"], tenant: SHOP }), expires_in: 300 }) as never; }));
    const old = await cookieFor({ roles: [] }, Date.now() - 1);
    const all = await Promise.all([sessionFrom(old), sessionFrom(old), sessionFrom(old)]);
    expect(all.map((s) => s?.roles[0])).toEqual(["SHOP_ADMIN", "SHOP_ADMIN", "SHOP_ADMIN"]);
    expect(calls).toHaveBeenCalledOnce();
    server.use(http.post(`${KC}/protocol/openid-connect/token`, () => problem(400, "X")));
    expect(await sessionFrom(await cookieFor({}, Date.now() - 1))).toBeNull();
  });
  it("guards every area", async () => {
    const g = await import("@/shared/server/session");
    const as = async (claims: object | null) => { jar.headers = claims ? await cookieFor(claims) : new Headers(); };
    await as(null);
    await expect(g.requireBuyer(SHOP, "/checkout")).rejects.toThrow("redirect:/login?next=%2Fcheckout");
    await as({ roles: ["CUSTOMER"] });
    await expect(g.requireBuyer(SHOP, "/checkout")).rejects.toThrow("redirect:/join?next=%2Fcheckout");
    await as({ roles: ["CUSTOMER"], tenant: "other" });
    await expect(g.requireBuyer(SHOP, "/checkout")).rejects.toThrow("redirect:/no-access");
    await as({ roles: ["CUSTOMER"], tenant: SHOP });
    await expect(g.requireBuyer(SHOP, "/")).resolves.toMatchObject({ tenant: SHOP });
    await expect(g.requireSeller(SHOP, "/seller", "orders")).rejects.toThrow("redirect:/no-access");
    await expect(g.requirePlatform("/platform")).rejects.toThrow("redirect:/no-access");
    await as({ roles: ["SHOP_STAFF"], tenant: SHOP });
    await expect(g.requireSeller(SHOP, "/seller", "orders")).resolves.toBeTruthy();
    await expect(g.requireSeller(SHOP, "/seller", "catalog")).rejects.toThrow("redirect:/no-access");
    await as({ roles: ["SHOP_ADMIN"], tenant: "other" });
    await expect(g.requireSeller(SHOP, "/seller", "catalog")).rejects.toThrow("redirect:/no-access");
    await as({ roles: ["PLATFORM_ADMIN"] });
    await expect(g.requirePlatform("/platform")).resolves.toBeTruthy();
  });
  it("ends the Keycloak session at sign-out", async () => {
    const { endKeycloakSession } = await import("@/shared/server/tokens");
    let sent = "";
    server.use(http.post(`${KC}/protocol/openid-connect/logout`, async ({ request }) => { sent = await request.text(); return new Response(null, { status: 204 }) as never; }));
    await endKeycloakSession("r-1");
    expect(sent).toContain("refresh_token=r-1");
  });
});

it("server calls name the shop, and a missing row is a 404 page", async () => {
  const api = await import("@/shared/server/api");
  server.use(http.get(`${API}/api/x`, ({ request }) => ok([request.headers.get("x-tenant-id"), request.headers.get("x-internal-token"), request.headers.get("authorization")])));
  expect(await api.publicApi(SHOP, "/api/x", 1, ["t"])).toEqual([SHOP, "internal", null]);
  const session = { accessToken: "tok", subject: "", email: null, name: null, roles: [], tenant: SHOP };
  expect(await api.sessionApi(session, SHOP, "/api/x")).toEqual([SHOP, "internal", "Bearer tok"]);
  server.use(http.get(`${API}/api/x`, () => problem(404, "RESOURCE_NOT_FOUND")));
  await expect(api.orNotFound(api.sessionApi(session, null, "/api/x"))).rejects.toThrow("not-found");
});

it("catalog calls build the documented addresses", async () => {
  const { catalogApi } = await import("@/features/catalog/server");
  const seen: string[] = [];
  server.use(http.get(`${API}/*`, ({ request }) => { seen.push(request.url.slice(API.length)); return ok([]); }));
  await catalogApi.shop(SHOP); await catalogApi.categories(SHOP); await catalogApi.product(SHOP, "a b");
  await catalogApi.products(SHOP, { category: 2, page: 0, size: 24, sort: "price_asc" }); await catalogApi.search(SHOP, { q: "red", page: 1 });
  expect(seen).toEqual(["/api/shop", "/api/categories", "/api/products/a%20b", "/api/products?category=2&page=0&size=24&sort=price_asc", "/api/search?q=red&page=1"]);
});

it("incomplete configuration names the setting but never its value", async () => {
  vi.resetModules();
  vi.stubEnv("AUTH_SECRET", "short-value");
  const { serverEnv } = await import("@/shared/config/env");
  expect(() => serverEnv()).toThrow(/AUTH_SECRET/);
  try { serverEnv(); } catch (e) { expect(String(e)).not.toContain("short-value"); }
  vi.stubEnv("AUTH_SECRET", SECRET);
});
