import type { Shop } from "../api/types";

const HEX = /^#[0-9a-f]{6}$/i;

const channels = (hex: string) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255);

export function luminance(hex: string): number {
  const [r = 0, g = 0, b = 0] = channels(hex).map((c) => (c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

export function contrast(a: string, b: string): number {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x) as [number, number];
  return (hi + 0.05) / (lo + 0.05);
}

const record = (v: unknown): Record<string, unknown> => (typeof v === "object" && v !== null ? (v as Record<string, unknown>) : {});

/** The shop's own colour, only when it is a plain hex value on which white text stays readable. */
export function shopBrand(shop: Shop | null): string | null {
  const colour = record(shop?.settings?.theme).primaryColor;
  return typeof colour === "string" && HEX.test(colour) && contrast(colour, "#ffffff") >= 4.5 ? colour : null;
}

export function shopTagline(shop: Shop): string | null {
  const t = shop.settings?.tagline;
  return typeof t === "string" && t.trim() ? t.trim() : null;
}

export const safeSwatch = (s: string | null | undefined) => (s && HEX.test(s) ? s : null);
