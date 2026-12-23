import { CategoryManager } from "@/features/seller";
import type { Category } from "@/shared/api/types";
import { sessionApi } from "@/shared/server/api";
import { requireSeller } from "@/shared/server/session";

export const metadata = { title: "Categories" };

export default async function Categories({ params }: { params: Promise<{ shop: string }> }) {
  const { shop } = await params;
  const session = await requireSeller(shop, "/seller/categories", "catalog");
  return <><h1 className="mb-6 text-2xl">Categories</h1><CategoryManager categories={await sessionApi<Category[]>(session, shop, "/api/categories")} /></>;
}
