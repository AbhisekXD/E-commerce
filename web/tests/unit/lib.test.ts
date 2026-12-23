import { describe, expect, it } from "vitest";
import { ApiError, errorText, toApiError } from "@/shared/api/errors";
import { niceMax } from "@/features/seller/RevenueChart";
import { productJsonLd } from "@/features/catalog/jsonLd";
import { toSort } from "@/features/catalog/sorts";
import { calendarDay, listed, money, percentOff, plural, priceRange } from "@/shared/lib/format";
import { contrast, shopBrand, shopTagline, safeSwatch } from "@/shared/lib/theme";
import { pageNumber, query, safeRedirect, slugify } from "@/shared/lib/url";
import { tshirt } from "./fixtures";

describe("format", () => {
  it("writes rupees the Indian way", () => {
    expect(money(499)).toBe("₹499");
    expect(money(125000)).toBe("₹1,25,000");
    expect(money(499.5)).toBe("₹499.50");
    expect(money(499.55)).toBe("₹499.55");
  });
  it("never rounds a discount up", () => {
    expect(percentOff(499, 699)).toBe(28);
    expect(percentOff(699, 699)).toBe(0);
    expect(percentOff(499, null)).toBe(0);
  });
  it("names ranges, counts and days", () => {
    expect(priceRange(1, 1)).toBe("₹1");
    expect(priceRange(1, 2)).toBe("From ₹1");
    expect(listed("Kurta", "M / Red")).toBe("Kurta, M / Red");
    expect(listed("Tote", "")).toBe("Tote");
    expect(plural(1, "item")).toBe("1 item");
    expect(plural(2, "item")).toBe("2 items");
    expect(calendarDay("2026-12-23")).toBe("23 Dec");
  });
  it("gives the chart a clean top", () => expect([0, 4, 11, 230, 7001].map(niceMax)).toEqual([100, 5, 20, 500, 10000]));
});

describe("url", () => {
  it.each([["//evil.test", "/"], ["https://evil.test/x", "/"], ["/\\evil.test", "/"], ["/\t/evil.test", "/"], ["javascript:alert(1)", "/"], [null, "/"], ["/cart?x=1#a", "/cart?x=1#a"]])(
    "safeRedirect(%s)", (input, out) => expect(safeRedirect(input)).toBe(out));
  it("builds short queries", () => expect(query({ q: "a b", page: undefined, category: null, empty: "" })).toBe("?q=a+b"));
  it("reads page numbers defensively", () => expect(["1", "3", "0", "-2", "x", undefined, "99999999", ["2"]].map(pageNumber)).toEqual([0, 2, 0, 0, 0, 0, 0, 1]));
  it("makes slugs", () => expect(slugify("  Café & Kurta — No. 5 ")).toBe("cafe-kurta-no-5"));
  it("ignores unknown sort orders", () => expect(["price_asc", "constructor", undefined].map(toSort)).toEqual(["price_asc", "newest", "newest"]));
});

describe("theme", () => {
  const shop = (settings: Record<string, unknown> | null) => ({ id: "1", slug: "a", name: "A", settings });
  it("accepts a readable hex colour only", () => {
    expect(shopBrand(shop({ theme: { primaryColor: "#7a2e4d" } }))).toBe("#7a2e4d");
    expect(shopBrand(shop({ theme: { primaryColor: "#ffd800" } }))).toBeNull();
    expect(shopBrand(shop({ theme: { primaryColor: "red;}</style><script>" } }))).toBeNull();
    expect(shopBrand(shop(null))).toBeNull();
  });
  it("keeps the default colours readable", () => {
    expect(contrast("#0b5c63", "#ffffff")).toBeGreaterThan(4.5);
    expect(contrast("#50646a", "#e6eeed")).toBeGreaterThan(4.5);
    expect(contrast("#14262a", "#f6b93b")).toBeGreaterThan(4.5);
    expect(contrast("#7a4a00", "#fdf1d9")).toBeGreaterThan(4.5);
    expect(contrast("#a92a20", "#fbeae8")).toBeGreaterThan(4.5);
    expect(contrast("#1c6b3c", "#e5f2ea")).toBeGreaterThan(4.5);
    expect(contrast("#7a8f8f", "#ffffff")).toBeGreaterThan(3);
  });
  it("reads tagline and swatch", () => {
    expect(shopTagline(shop({ tagline: " Cotton " }))).toBe("Cotton");
    expect(shopTagline(shop({ tagline: 3 }))).toBeNull();
    expect(safeSwatch("url(x)")).toBeNull();
  });
});

describe("errors", () => {
  it("keeps the API's details", () => {
    const e = toApiError(422, { code: "INSUFFICIENT_STOCK", message: "Only 2 left", fieldErrors: null, details: null, traceId: "t1" });
    expect(e).toMatchObject({ status: 422, code: "INSUFFICIENT_STOCK", fieldErrors: [], traceId: "t1", retryable: false });
  });
  it("copes with proxies and newer APIs", () => {
    expect(toApiError(503, "<html>")).toMatchObject({ code: "SERVICE_UNAVAILABLE", retryable: true });
    expect(toApiError(429, null).code).toBe("RATE_LIMITED");
    expect(toApiError(418, { code: "BRAND_NEW" }).code).toBe("INTERNAL_ERROR");
  });
  it("always tells people something useful", () => {
    for (const code of ["NETWORK_ERROR", "TIMEOUT", "RATE_LIMITED", "SERVICE_UNAVAILABLE", "INSUFFICIENT_STOCK", "CONCURRENT_MODIFICATION", "FORBIDDEN", "UNAUTHORIZED"] as const) {
      expect(errorText(new ApiError(1, code, "raw"))).not.toContain("raw");
    }
    expect(errorText(new ApiError(500, "INTERNAL_ERROR", "raw", [], {}, "abc"))).toContain("abc");
    expect(errorText(new ApiError(422, "BUSINESS_RULE_VIOLATION", "Still has products"))).toBe("Still has products");
    expect(errorText("odd")).toMatch(/went wrong/);
  });
});

it("product data cannot break out of its script tag", () => {
  const html = productJsonLd({ ...tshirt, name: "</script><script>alert(1)" });
  expect(html).not.toContain("<");
  expect(JSON.parse(html)).toMatchObject({ name: "</script><script>alert(1)", offers: { lowPrice: 499, highPrice: 549 } });
});
