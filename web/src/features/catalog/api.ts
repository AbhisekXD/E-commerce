import "server-only";
import type { Category, Page, ProductCard, ProductPage, Shop } from "@/shared/api/types";
import { query } from "@/shared/lib/url";
import { publicApi } from "@/shared/server/api";
import type { Sort } from "./sorts";

export const catalogApi = {
  shop: (shopId: string) => publicApi<Shop>(shopId, "/api/shop", 300, ["shop"]),
  categories: (shopId: string) => publicApi<Category[]>(shopId, "/api/categories", 300, ["categories", "catalog"]),
  products: (shopId: string, p: { category?: number; page?: number; size?: number; sort?: Sort }) =>
    publicApi<Page<ProductCard>>(shopId, `/api/products${query(p)}`, 60, ["products", "catalog"]),
  product: (shopId: string, slug: string) =>
    publicApi<ProductPage>(shopId, `/api/products/${encodeURIComponent(slug)}`, 600, [`product:${slug}`, "catalog"]),
  search: (shopId: string, p: { q: string; category?: number | undefined; page?: number; size?: number }) =>
    publicApi<Page<ProductCard>>(shopId, `/api/search${query(p)}`, 30, ["products", "catalog"]),
};
