import { z } from "zod";
import type { AdminProduct } from "@/shared/api/types";
import { slugify } from "@/shared/lib/url";

export interface DraftValue { value: string; swatch: string | null }
export interface DraftOption { name: string; values: DraftValue[] }
export interface DraftVariant { sku: string; price: string; mrp: string; stock: string; include: boolean }
export interface ProductDraft {
  name: string; slug: string; categoryId: string; description: string; attributes: { key: string; value: string }[];
  options: DraftOption[]; variants: Record<string, DraftVariant>;
}
export interface Combination { key: string; values: Record<string, string>; label: string }

export const MAX_COMBINATIONS = 100;
export const emptyVariant: DraftVariant = { sku: "", price: "", mrp: "", stock: "0", include: true };

const usable = (options: DraftOption[]) => options
  .map((o) => ({ name: o.name.trim(), values: o.values.map((v) => v.value.trim()).filter(Boolean) }))
  .filter((o) => o.name && o.values.length > 0);

/** Every mix of option values. A product without options has exactly one. */
export function combinations(options: DraftOption[]): Combination[] {
  let all: Combination[] = [{ key: "", values: {}, label: "Single item" }];
  for (const o of usable(options)) {
    all = all.flatMap((c) => o.values.map((v) => ({
      key: `${c.key}|${v.toLowerCase()}`, values: { ...c.values, [o.name]: v }, label: c.key ? `${c.label} / ${v}` : v,
    })));
  }
  return all;
}

export const suggestSku = (slug: string, c: Combination) =>
  [slugify(slug), ...Object.values(c.values).map(slugify)].filter(Boolean).join("-").toUpperCase().slice(0, 60);

const moneyText = (what: string) => z.string().trim().regex(/^\d{1,8}(\.\d{1,2})?$/, `Enter ${what} in rupees, for example 499`).transform(Number);
export const priceField = moneyText("a price").refine((n) => n > 0, "The price must be more than 0");
export const mrpField = z.string().trim().transform((s) => s || null).pipe(z.union([z.null(), moneyText("the MRP")]));

const variantSchema = z.object({
  sku: z.string().trim().min(1, "Enter an item code").max(64, "Use at most 64 characters"),
  price: priceField, mrp: mrpField,
  stock: z.string().trim().regex(/^\d{1,6}$/, "Enter a whole number").transform(Number),
}).refine((v) => v.mrp === null || v.mrp >= v.price, { path: ["mrp"], error: "MRP cannot be lower than the price" });

const basicsSchema = z.object({
  name: z.string().trim().min(2, "Enter a name").max(200, "Use at most 200 characters"),
  slug: z.string().trim().regex(/^[a-z0-9]+(-[a-z0-9]+)*$/, "Use small letters, digits and single dashes"),
  categoryId: z.string().min(1, "Choose a category").transform(Number),
});

export type FormErrors = Record<string, string>;

export const toAttributes = (rows: ProductDraft["attributes"]) =>
  Object.fromEntries(rows.map((r) => [r.key.trim(), r.value.trim()] as const).filter(([k, v]) => k && v));

const noteIn = (errors: FormErrors) => (prefix: string, issues: z.core.$ZodIssue[]) => {
  for (const i of issues) errors[prefix + String(i.path[0])] ??= i.message;
};

/** The chosen combinations as the API wants them. Problems are added to `errors`. */
export function readVariants(combos: Combination[], row: (key: string) => DraftVariant, slug: string, errors: FormErrors) {
  const skus = new Set<string>();
  return combos.flatMap((c) => {
    const draft = row(c.key);
    if (!draft.include) return [];
    const v = variantSchema.safeParse({ ...draft, sku: draft.sku || suggestSku(slug, c) });
    if (!v.success) { noteIn(errors)(`variant-${c.key}-`, v.error.issues); return []; }
    if (skus.has(v.data.sku)) errors[`variant-${c.key}-sku`] = "This code is used twice";
    skus.add(v.data.sku);
    return [{ sku: v.data.sku, price: v.data.price, mrp: v.data.mrp, values: c.values, initialStock: v.data.stock }];
  });
}

/** Combinations the product does not have yet: those with the new value, or without one the gaps between existing values. */
export function missingCombinations(p: Pick<AdminProduct, "options" | "variants">, optionId: number, newValue: string): Combination[] {
  const wanted = newValue.trim();
  const made = new Set(p.variants.map((v) => p.options.map((o) => `|${o.values.find((x) => v.optionValueIds.includes(x.id))?.value.toLowerCase() ?? ""}`).join("")));
  return combinations(p.options.map((o) => ({
    name: o.name, values: wanted && o.id === optionId ? [{ value: wanted, swatch: null }] : o.values,
  }))).filter((c) => !made.has(c.key));
}

/** Turns the draft into the request body, or into messages keyed by field id. */
export function buildProduct(d: ProductDraft): { body: Record<string, unknown> } | { errors: FormErrors } {
  const errors: FormErrors = {};
  const note = noteIn(errors);
  const basics = basicsSchema.safeParse(d);
  if (!basics.success) note("", basics.error.issues);

  const names = d.options.map((o) => o.name.trim().toLowerCase());
  d.options.forEach((o, i) => {
    const values = o.values.map((v) => v.value.trim().toLowerCase()).filter(Boolean);
    if (!names[i]) errors[`option-${i}`] = "Name this option or remove it";
    else if (names.indexOf(names[i] ?? "") !== i) errors[`option-${i}`] = "Two options have the same name";
    else if (values.length === 0) errors[`option-${i}`] = "Add at least one value";
    else if (new Set(values).size !== values.length) errors[`option-${i}`] = "A value appears twice";
  });

  const combos = combinations(d.options);
  if (combos.length > MAX_COMBINATIONS) errors.variants = `That makes ${combos.length} variants. Use at most ${MAX_COMBINATIONS}.`;
  const variants = readVariants(combos, (key) => d.variants[key] ?? emptyVariant, d.slug, errors);
  if (variants.length === 0 && Object.keys(errors).length === 0) errors.variants = "Keep at least one variant";
  if (Object.keys(errors).length > 0 || !basics.success) return { errors };

  return {
    body: {
      ...basics.data, description: d.description.trim() || null, attributes: toAttributes(d.attributes),
      options: d.options.map((o) => ({
        name: o.name.trim(),
        values: o.values.filter((v) => v.value.trim()).map((v) => (v.swatch ? { value: v.value.trim(), swatch: v.swatch } : { value: v.value.trim() })),
      })),
      variants,
    },
  };
}
