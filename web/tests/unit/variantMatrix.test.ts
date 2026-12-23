import { describe, expect, it } from "vitest";
import { choose, findVariant, imagesFor, isValueAvailable, selectionFor, swatchFor } from "@/features/catalog/variantMatrix";
import { tshirt } from "./fixtures";

describe("variant matrix", () => {
  it("finds L / Blue", () => expect(findVariant(tshirt, { 1: 12, 2: 32 })?.sku).toBe("TS-L-BLUE"));
  it("has no M / Blue", () => expect(findVariant(tshirt, { 1: 11, 2: 32 })).toBeUndefined());
  it("greys out Blue when M is chosen", () => expect(isValueAvailable(tshirt, { 1: 11, 2: 31 }, 2, 32, {})).toBe(false));
  it("respects live sold-out", () => expect(isValueAvailable(tshirt, { 1: 12, 2: 31 }, 2, 32, { 5003: "OUT_OF_STOCK" })).toBe(false));
  it("moves to an existing variant when the mix is not made", () => expect(choose(tshirt, { 1: 11, 2: 31 }, 2, 32, {})).toEqual({ 1: 12, 2: 32 }));
  it("prefers one in stock", () => {
    const page = { ...tshirt, variants: [...tshirt.variants, { id: 5004, sku: "X", optionValueIds: [11, 32], price: 1, mrp: null, stock: "OUT_OF_STOCK" as const }] };
    expect(choose({ ...page, variants: page.variants.filter((v) => v.id !== 5004) }, { 1: 11, 2: 31 }, 2, 32, {})).toEqual({ 1: 12, 2: 32 });
    expect(choose(page, { 1: 11, 2: 31 }, 2, 32, {})).toEqual({ 1: 11, 2: 32 });
  });
  it("starts from a variant, or from the first one", () => {
    expect(selectionFor(tshirt, 5002)).toEqual({ 1: 11, 2: 31 });
    expect(selectionFor(tshirt, 1)).toEqual({ 1: 12, 2: 31 });
  });
  it("handles a product without options", () => {
    const one = { ...tshirt, options: [], variants: [{ id: 1, sku: "A", optionValueIds: [], price: 1, mrp: null, stock: "IN_STOCK" as const }] };
    expect(findVariant(one, selectionFor(one, null))?.id).toBe(1);
  });
  it("shows the chosen colour's photos, else the general ones", () => {
    const page = { ...tshirt, content: { description: null, attributes: null, images: ["all"], imagesByOptionValue: { "32": ["blue"] } } };
    expect(imagesFor(page, { 1: 12, 2: 32 })).toEqual(["blue"]);
    expect(imagesFor(page, { 1: 12, 2: 31 })).toEqual(["all"]);
    expect(swatchFor(page, { 1: 12, 2: 32 })).toBe("#1976d2");
  });
});
