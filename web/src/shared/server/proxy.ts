import "server-only";

/** Only these leave through the browser proxy. /api/internal must never be here: the proxy adds the internal token. */
const ALLOWED = new Set(["me", "cart", "wishlist", "orders", "payments", "notifications", "products", "search", "categories", "admin", "platform"]);
const SEGMENT = /^[A-Za-z0-9_-]{1,160}$/;

/** The API path for a proxied call, or null when the call is not allowed. */
export function proxiedPath(segments: string[]): string | null {
  const [area] = segments;
  if (!area || !ALLOWED.has(area) || !segments.every((s) => SEGMENT.test(s))) return null;
  if (area === "payments" && segments[1] === "webhooks") return null;
  return `/api/${segments.join("/")}`;
}

/** Writes after which cached product lists and pages of the shop are out of date. */
export const changesCatalog = (method: string, path: string): boolean =>
  method !== "GET" && /^\/api\/admin\/(products|variants|categories|media)(\/|$)/.test(path) && !path.endsWith("/upload-url");

/**
 * Shops on sibling subdomains count as "same site", so SameSite cookies alone would let one shop's page
 * write to another. Every write must come from a page on this very host.
 */
export function sameOrigin(method: string, headers: Headers): boolean {
  if (method === "GET" || method === "HEAD") return true;
  const origin = headers.get("origin");
  if (!origin) return false;
  try {
    return new URL(origin).host === headers.get("host");
  } catch {
    return false;
  }
}
