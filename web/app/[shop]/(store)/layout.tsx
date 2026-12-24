import type { ReactNode } from "react";
import { catalogApi } from "@/features/catalog/server";
import { StoreFooter, StoreHeader } from "@/features/shell";

export default async function StoreLayout({ children, params }: { children: ReactNode; params: Promise<{ shop: string }> }) {
  const { shop: id } = await params;
  const [shop, categories] = await Promise.all([catalogApi.shop(id), catalogApi.categories(id)]);
  return (
    <>
      <StoreHeader shop={shop} categories={categories} />
      <main id="main" tabIndex={-1} className="flex-1 outline-none">{children}</main>
      <StoreFooter shop={shop} categories={categories} />
    </>
  );
}
