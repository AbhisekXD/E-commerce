/** Only paths on this site: "//evil.test", "/\\evil.test" and full URLs fall back. */
export function safeRedirect(next: string | null | undefined, fallback = "/"): string {
  if (!next?.startsWith("/")) return fallback;
  try {
    const url = new URL(next, "http://site.invalid");
    return url.origin === "http://site.invalid" ? url.pathname + url.search + url.hash : fallback;
  } catch {
    return fallback;
  }
}

/** Drops empty values, so URLs stay short and cache keys stay stable. */
export function query(params: Record<string, string | number | boolean | null | undefined>): string {
  const q = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== null && v !== "") q.set(k, String(v));
  const s = q.toString();
  return s ? `?${s}` : "";
}

export function pageNumber(raw: string | string[] | undefined): number {
  const n = Number(first(raw));
  return Number.isInteger(n) && n > 1 && n < 10_000 ? n - 1 : 0;
}

export const first = (raw: string | string[] | undefined) => (Array.isArray(raw) ? raw[0] : raw);
export const slugify = (s: string) =>
  s.normalize("NFKD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "").slice(0, 120);
