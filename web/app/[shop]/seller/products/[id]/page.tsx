import Link from "next/link";
import { notFound } from "next/navigation";
import { ProductEditor } from "@/features/seller";
import type { AdminProduct, Category } from "@/shared/api/types";
import { orNotFound, sessionApi } from "@/shared/server/api";
import { requireSeller } from "@/shared/server/session";
import { Tag } from "@/shared/ui";

export const metadata = { title: "Edit product" };

export default async function EditProduct({ params }: { params: Promise<{ shop: string; id: string }> }) {
  const { shop, id } = await params;
  if (!/^\d{1,18}$/.test(id)) notFound();
  const session = await requireSeller(shop, `/seller/products/${id}`, "catalog");
  const [product, categories] = await Promise.all([
    orNotFound(sessionApi<AdminProduct>(session, shop, `/api/admin/products/${id}`)), sessionApi<Category[]>(session, shop, "/api/categories"),
  ]);
  return (
    <>
      <p><Link href="/seller/products" className="quiet-link inline-flex min-h-6 items-center text-muted">All products</Link></p>
      <div className="mt-3 mb-8 flex flex-wrap items-center gap-x-4 gap-y-2">
        <h1 className="text-2xl">{product.name}</h1><Tag tone={product.active ? "ok" : "neutral"}>{product.active ? "Shown" : "Hidden"}</Tag>
        {product.active && <Link href={`/p/${product.slug}`} className="quiet-link">View in shop</Link>}
      </div>
      <ProductEditor product={product} categories={categories} />
    </>
  );
}
