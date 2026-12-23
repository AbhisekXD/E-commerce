import Link from "next/link";
import { NewProductForm } from "@/features/seller";
import type { Category } from "@/shared/api/types";
import { sessionApi } from "@/shared/server/api";
import { requireSeller } from "@/shared/server/session";
import { buttonClass, Empty } from "@/shared/ui";

export const metadata = { title: "New product" };

export default async function NewProduct({ params }: { params: Promise<{ shop: string }> }) {
  const { shop } = await params;
  const session = await requireSeller(shop, "/seller/products/new", "catalog");
  const categories = await sessionApi<Category[]>(session, shop, "/api/categories");
  return (
    <>
      <p><Link href="/seller/products" className="quiet-link inline-flex min-h-6 items-center text-muted">All products</Link></p>
      <h1 className="mt-3 mb-8 text-2xl">New product</h1>
      {categories.length > 0
        ? <NewProductForm categories={categories} />
        : <Empty title="Add a category first" action={<Link href="/seller/categories" className={buttonClass()}>Go to categories</Link>}>Every product belongs to a category.</Empty>}
    </>
  );
}
