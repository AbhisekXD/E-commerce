import type { ProductPage, StockMap, Variant } from "@/shared/api/types";

/** Option id to value id. */
export type Selection = Record<number, number>;

export function findVariant(page: ProductPage, sel: Selection): Variant | undefined {
  const ids = Object.values(sel);
  return page.variants.find((v) => v.optionValueIds.length === ids.length && ids.every((id) => v.optionValueIds.includes(id)));
}

export const stockOf = (v: Variant, stock: StockMap) => stock[v.id] ?? v.stock;

/** A value can be chosen when some in-stock variant has it together with the other current choices. */
export function isValueAvailable(page: ProductPage, sel: Selection, optionId: number, valueId: number, stock: StockMap): boolean {
  return page.variants.some((v) =>
    stockOf(v, stock) !== "OUT_OF_STOCK" && v.optionValueIds.includes(valueId) &&
    Object.entries(sel).every(([o, val]) => Number(o) === optionId || v.optionValueIds.includes(val)));
}

/** Choosing a value that does not exist with the other choices moves to the nearest variant that has it. */
export function choose(page: ProductPage, sel: Selection, optionId: number, valueId: number, stock: StockMap): Selection {
  const next = { ...sel, [optionId]: valueId };
  if (findVariant(page, next)) return next;
  const others = Object.values(sel);
  const score = (v: Variant) => (stockOf(v, stock) === "OUT_OF_STOCK" ? 0 : 100) + v.optionValueIds.filter((id) => others.includes(id)).length;
  const best = page.variants.filter((v) => v.optionValueIds.includes(valueId)).sort((a, b) => score(b) - score(a))[0];
  return best ? selectionFor(page, best.id) : next;
}

export function selectionFor(page: ProductPage, variantId: number | null): Selection {
  const v = page.variants.find((x) => x.id === variantId) ?? page.variants[0];
  const sel: Selection = {};
  for (const o of page.options) {
    const value = o.values.find((val) => v?.optionValueIds.includes(val.id));
    if (value) sel[o.id] = value.id;
  }
  return sel;
}

export function imagesFor(page: ProductPage, sel: Selection): string[] {
  const content = page.content;
  for (const id of Object.values(sel)) {
    const own = content?.imagesByOptionValue?.[String(id)];
    if (own?.length) return own;
  }
  return content?.images ?? [];
}

export function swatchFor(page: ProductPage, sel: Selection): string | null {
  for (const o of page.options) {
    const swatch = o.values.find((v) => v.id === sel[o.id])?.swatch;
    if (swatch) return swatch;
  }
  return null;
}
